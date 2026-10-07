# 苍穹外卖（sky-take-out）· 库存一致性与高并发改造

> **关于来源，我先说清楚：本项目的业务骨架来自黑马程序员《苍穹外卖》(sky-take-out) 教学项目
> （`sky-common / sky-pojo / sky-server` 是它的原始包结构），我在其之上做了深度改造。**
>
> **骨架不是我写的；下面从第二节开始的改造清单是我写的。**
>
> 之所以不藏这件事：这套包结构在 Java 圈里谁都认得出来，藏没有意义。更重要的是 ——
> 教学项目人人都有，但能把它改到「不超卖、扛得住压测、每一条改动都有实测数字」，不是人人都会做。
> **这份工作的价值在「改造」，不在「重写」。**
>
> 全文所有量化数据均为本机实测，压测计划与统计脚本都在 `jmeter/`，可复现。

**一句话：把「优化」从形容词变成可复现的数字 —— 缓存改造后菜品查询 QPS 提升约 4.1 倍，P95 从 59ms 降至 4ms。**

---

## 一、结果先看

**A/B 对照实验，唯一变量 = 缓存开关**；30 并发 / Ramp-up 2s / 200 循环 = 6000 请求/轮，两轮重复执行。

| 指标 | A · 缓存开 | B · 缓存关 | 差距 |
|---|---|---|---|
| QPS | 2798 / 2727 | 682 / 665 | **≈ 4.1 倍** |
| avg | 1.7 / 1.0 ms | 35.4 / 36.0 ms | ≈ 25 倍 |
| P95 | 4 ms | 59 ms | ≈ 15 倍 |
| 错误率 | 0% | 0% | — |

> 两轮数字高度重合，排除单次波动。完整实验设计、复现步骤、踩坑记录见 `jmeter/README.md`。

---

## 二、库存与缓存一致性（核心主线）

> 目标只有一个：**不超卖**。当前库存架构 = **「MySQL 为权威 + Redis 为副本」**。

### 2.1 Redis 原子扣库存 — Lua 脚本

**做法**：把「校验库存 + 扣减库存」写进同一个 Lua 脚本，由 Redis 原子执行。

**为什么**：朴素的 `GET → 判断 → DECR` 是典型的 **check-then-act**。两个并发请求可能都读到「库存剩 1」、都判定「够」，然后各扣一次 → **超卖**。Redis 执行 Lua 期间不会插入其他命令，这两步对外就是一次不可分割的操作。

**代价（必须知道）**：Lua 执行期间会**阻塞 Redis 的其他命令**，脚本越复杂阻塞越久。所以脚本里只放必要的读-判-写，不放任何复杂逻辑。

**返回值设计**（`InventoryService` 常量）：

| 值 | 常量名 | 含义 | 调用方处理 |
|---|---|---|---|
| `1` | `STOCK_OK` | 扣减成功 | 继续 |
| `0` | `STOCK_NOT_ENOUGH` | 库存不足 | 正常业务拒绝，提示用户 |
| `-1` | `STOCK_NOT_INIT` | Redis 里没有这个 key | **系统故障**：同步没做 / key 被清，要告警 |
| `-2` | `STOCK_ERROR` | 脚本执行异常（连接 / 超时） | 走异常分支 |

**不靠异常兜底，靠返回值分支** —— 业务拒绝和系统故障必须区分开，否则会把「故障」伪装成「售罄」。

> ⚠️ **诚实边界**：这套原子扣减目前通过 **`POST /user/inventory/decrement` 独立接口**验证（压测脚本也调它），**尚未接入 `submitOrder` 下单主流程** —— 下单链路当前仍以数据库 `dish.stock` 为准。接进主流程是下一步计划。

### 2.2 库存初始化同步 — `fillMissing()` 只补不覆盖

**做法**：把 MySQL 库存灌入 Redis，但只用 **`setIfAbsent`** 写「Redis 里不存在的 key」。

**为什么**：如果无脑 `SET`，会把 Redis 里**已经扣减过的库存冲回初始值** —— 用户刚下单扣掉的量被还原，下一次下单又多扣一次，**等于自己制造超卖**。只补缺失、不覆盖已有值，是这条路径上最容易被忽略的坑。

**两个入口，安全性完全不同**：

| 接口 | 方法 | 行为 |
|---|---|---|
| `POST /admin/inventory/sync` | `fillMissing()` | ✅ 安全：只补缺失 |
| `POST /admin/inventory/init` | `initAll()` | ⚠️ **慎用**：全量 `SET` 覆盖，会把 Redis 里的实时扣减冲回 MySQL 值，只应在首次初始化时调用 |

> ⚠️ **已知缺口（补货同步）**：商家在 MySQL 里**调大库存后，Redis 不会自动更新** —— 当前只有「key 缺失时兜底补齐」（每小时）和「管理员手动 init」两条路。
> 这也是为什么 SQL 层保留了 `WHERE stock >= #{number}` 的条件更新（见 2.5）—— **不完全信任缓存**。

### 2.3 定时兜底对账

**做法**：`MyTask.inventorySyncTask()` 每小时跑一次 `fillMissing()`，补齐 Redis 中缺失的库存 key（应对 Redis 重启 / 缓存被清 / 新品上架）。

**代价与取舍**：不一致窗口最长 **1 小时**。选 1 小时的理由：该操作只做「补缺失」（一次全表查 + 逐 key `setIfAbsent`），代价极低；但它**再密也不会覆盖已有值**，所以频率只影响「缺 key 的恢复速度」，**不影响正确性**。

### 2.4 超时未支付回补 — `OrderTask.recoverStock()`

**做法**：每 2 小时扫一次「最近 2 小时内已取消的订单」→ 回补 **DB 库存（权威）+ Redis 库存（副本）** → 打幂等标记。

**三条设计细节**：

1. **幂等靠标记，不靠时间**：查询在 XML 里按 `stock_restored = 0/NULL` 过滤，配合 `markStockRestored()` —— 处理过就不再捞，**重复执行安全**。
2. **Redis 是副本，缺失就不动**：回补前先 `hasKey` 判断，key 不存在就跳过（交给 2.3 兜底），**避免把「副本缺失」误当成「库存为 0」处理**。
3. **空明细订单也要打标记**：代码里 `if (orderDetails != null)` 是**防御性判空**；而**无论有没有明细，处理完都写幂等标记** —— 否则空明细订单会被**每轮反复捞出**，形成死循环。

   > 面试官看到 `if (orderDetails != null)` 常会追问：「什么情况下会只有扣减没有明细？」
   > 我的回答：这是**防御 + 幂等设计**，不是已知漏洞 —— 正常路径下「扣库存」和「写明细」在同一笔订单事务里，但定时任务不该假设上游数据永远完整；**宁可多一个判空分支，也不要让一条脏数据把整个扫描任务卡死**。

### 2.5 防超卖双保险

**做法**：SQL 层同样限制 `UPDATE dish SET stock = stock - #{number} WHERE id = ? AND stock >= #{number}`（`DishMapper`）。

**为什么**：**不完全信任缓存**。即使 Redis 侧出现脏数据或脚本异常，数据库层的条件更新仍能挡住超卖 —— 这是最后一道闸。

> ⚠️ **已知缺口（跨层补偿）**：如果出现「Redis 扣减成功、SQL 更新 0 行」，理论上需要把 Redis 的扣减**补偿回去**。**当前两者还是两条独立路径**（见 2.1 的边界说明），所以补偿逻辑**尚未实现** —— 这是接入主流程时要一并解决的。

---

## 三、压测实验设计与踩坑

### 3.1 实验矩阵（跑过的所有配置，含失败的）

| 轮次 | 线程 | Ramp-up | 循环 | 请求数 | QPS | 说明 |
|---|---|---|---|---|---|---|
| 冒烟 | 1 | 1s | 1 | 1 | — | 连通性验证 |
| 试探 A | 30 | 2s | 20 | 600 | — | 快速爬坡 |
| **试探 B** | **30** | **10s** | **20** | **600** | **62** | ← 就是这一轮踩到 Ramp-up 稀释 |
| **正式** | **30** | **2s** | **200** | **6000** | **2798 / 2727** | 两轮重复，用于 A/B 对比 |

> 把失败的配置也列出来，是因为**踩坑过程本身就是能力证据**。

### 3.2 正式实验设计

- **被测对象**：本地启动的 `sky-server`（Spring Boot 内嵌 Tomcat）+ 本机 MySQL / Redis
- **接口**：`GET /user/dish/list?categoryId=16`（用户端菜品查询，带 Redis 缓存）
- **唯一结构化变量**：`DishController` 的**缓存读写开关**（其余配置完全一致）
- 30 并发 / Ramp-up 2s / 200 循环 = 6000 请求/轮，两轮重复，结果高度重合 → 排除单次波动
- **认证**：用户端接口手工签发 JWT（`TokenGen.java`，与 `JwtTokenUserInterceptor` 同一 `JwtUtil` + secret）

### 3.3 踩的坑

| 现象 | 根因 |
|---|---|
| **首轮 QPS 仅 62**（配置 `30 / 10 / 20`） | **Ramp-up 稀释**：600 ÷ 62 ≈ 9.7s，几乎等于整个 Ramp-up 周期 —— 测试结束时线程才刚爬满。**QPS 反映的是加压节奏，不是服务容量。** Ramp-up 收到 2s、循环提到 200 后，QPS 才回到 2798。**教训：Ramp-up 会污染结论，必须先固定它再比 A/B。** |
| 「无缓存」组和缓存组一样快 | **对照组假关闭**：注释未生效。用**响应特征**（avg 0.6ms ≈ 内存操作）反推发现异常，而不是因为「改了配置」就默认生效。 |
| `/admin/dish/list` 返回 400 | 路径被 `/{id}` 接走（`"list"` 转 Long 失败）→ 查错误体 → 查 `Resolved` 日志 → 回到 Controller 源码定位。 |

> 这三条是整份 README 里最值钱的部分 —— **它证明这些数字是我动手跑出来的，不是一个抄来的表格。**

---

## 四、其他模块改造

- **ZSet 销量排行**：下单后按菜品维度 `incrementScore(Constant.DISH_RANK, name, number)` 累积销量。
  > ⚠️ 当前只做了**写入侧**；TopN 读取接口尚未落地（已知缺口）。
- **下单防重复提交**：`ConcurrentHashMap.putIfAbsent(userId, now)` 占位，**TTL = 5 秒**（`TimeOut = 5000L`），并由 `TaskScheduler` 在 5 秒后主动 `remove` 释放 —— 用户下单失败也只需等 5 秒即可重试，无需人工清理。
  > ⚠️ **已知短板**：`ConcurrentHashMap` 只在**单机**有效，多实例部署必须换成 Redis `SETNX`。
- **报表统计并行化**：`/admin/order/statistics` 的 3 个状态计数原本串行，改为 `CompletableFuture.supplyAsync(..., stateTaskExecutor)` + `allOf().join()` 并行，用**独立线程池**避免污染公共池。
  > ⚠️ 这条**尚未量化**（未测并行前后耗时差），所以只写做法、不写数字。
- **JVM 启动快照**：`JvmMonitor` 用 `ManagementFactory` 的 MXBean 打印启动参数 / 堆配置 / GC 收集器 / CPU 核数，便于每次启动核对 JVM 参数。
  > ⚠️ 仅**启动时一次性打印**；周期采样 / GC 日志分析 / OOM dump 排查尚未落地。

---

## 五、工程化

- **自建提交门禁**：提交前跑 `mvn test`，不通过就中止提交，避免把红灯提交进仓库。
- **改造拆为 15 个任务包**：当前 **13 个已落地**，剩余 2 个为 HTTPS 部署、缓存穿透进阶。
- **密钥不入库**：密码 / token 一律环境变量注入；压测脚本内嵌的 JWT 已脱敏为 `REPLACE_WITH_USER_TOKEN`。

---

## 六、关键文件索引

| 内容 | 路径 |
|---|---|
| Lua 原子扣库存 | `sky-server/src/main/java/com/sky/service/impl/InventoryServiceImpl.java` |
| 扣减返回值定义 | `sky-server/src/main/java/com/sky/service/InventoryService.java` |
| 扣减接口（含分支处理） | `sky-server/src/main/java/com/sky/controller/user/InventoryController.java` |
| 库存同步（补缺失 / 初始化） | `sky-server/src/main/java/com/sky/service/impl/InventorySyncServiceImpl.java` |
| 库存同步接口（admin） | `sky-server/src/main/java/com/sky/controller/admin/InventorySyncController.java` |
| 定时任务（同步 / 预热 / 清理 / 统计 / 在线数） | `sky-server/src/main/java/com/sky/Task/MyTask.java` |
| 超时订单库存回补 | `sky-server/src/main/java/com/sky/Task/OrderTask.java` |
| JVM 启动快照 | `sky-server/src/main/java/com/sky/monitor/JvmMonitor.java` |
| JMeter 压测计划 | `jmeter/pack8.jmx` |
| 压测统计脚本 | `jmeter/pack8-stat.ps1` |
| 压测报告与复现步骤 | `jmeter/README.md` |
| 库存相关 DDL | `sql/11_库存相关字段.sql` |

---

## 七、技术栈与环境

Java · Spring Boot 2.7 · MyBatis-Plus · MySQL · Redis（Lua / ZSet / Hash / 缓存）· Druid · JMeter · Maven

**运行环境**：JDK 17.0.20 · Maven 3.9.9 · Spring Boot 2.7.3 · JMeter（非 GUI 模式）
（MySQL / Redis 使用本机默认配置）

---

## 八、诚实的边界

- 基础业务骨架来自黑马程序员《苍穹外卖》教学项目，增量集中在**库存一致性、缓存与压测、工程化**三块。
- **Redis 原子扣减目前是独立接口，尚未接入下单主流程**（详见 2.1 / 2.5）—— 这是当前最大的一处未闭环。
- 压测在**本地环境**进行，**不代表生产环境表现**；数字说明的是「缓存这一项改动的相对收益」，不是绝对容量。
- 仓库内不含任何真实密钥、账号与生产数据。
- 未完成项：HTTPS 部署、缓存穿透进阶（布隆过滤器）、排行 TopN 读取、补货同步、跨层补偿。
