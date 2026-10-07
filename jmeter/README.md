# 包 8 · 菜品缓存 A/B 压测报告（2026-09-30）

## 实验设计

- **对象**：`GET /user/dish/list?categoryId=16`（用户端菜品查询，带 Redis 缓存）
- **压力**：JMeter 非 GUI 模式，**30 并发 / Ramp-up 2s / 200 循环 = 6000 请求/轮**，每组 2 轮
- **对照**：两组唯一变量 = `DishController` 缓存读写开关（A 组开 / B 组注释后重启）
- **认证**：用户端接口手工签发 JWT（`TokenGen.java`，与 `JwtTokenUserInterceptor` 同一 `JwtUtil` + secret）
- **数据完整性**：每组两轮结果几乎重合 + 全程 0 错误，数字可信

## 结果

| 指标 | A · 缓存命中 | B · 无缓存 | 差距 |
|---|---|---|---|
| QPS | 2798 / 2727 | 682 / 665 | **≈ 4.1 倍** |
| avg | 1.7 / 1.0 ms | 35.4 / 36 ms | ≈ 25 倍 |
| P95 | 4 ms | 59 ms | **≈ 15 倍** |
| P99 | 7 ms | 76 ms | ≈ 11 倍 |
| 错误率 | 0% | 0% | — |

**结论**：缓存使菜品查询 QPS 提升约 4.1 倍，P95 下降约 15 倍。无缓存组 avg 35ms 的构成 = MySQL 查询 + Druid 连接池排队（30 并发 vs 默认 10 连接），与架构分析一致。

## 复现方式

```bat
:: 1. 启动服务（默认 A 组：缓存开）
:: 2. 修改 jmeter\pack8.jmx 中 HeaderManager 的 token 为有效用户 JWT（TokenGen 生成）
jmeter -n -t jmeter\pack8.jmx -l result-run.jtl -f
:: 3. B 组：注释 DishController 读缓存段 + set 段 → 重启 → 重复压测 → 改回
:: 4. 统计：powershell -File jmeter\pack8-stat.ps1（修改脚本内文件路径）
```

## 过程坑（面试素材）

1. **Ramp-up 稀释**：初版 30/10/20（600 请求 10 秒）QPS 仅 62——线程未爬满活已干完，QPS 反映的是 Ramp-up 节奏而非服务容量；改 30/2/200 后才出真实数字
2. **对照组假关闭**：B 组注释代码未生效时 avg 与 A 组同为 0.6ms——**用响应特征反推对照组有效性**，而非相信"我改过了"
3. **400 的伪装**：`/admin/dish/list` 被 `/{id}` 路径变量接口接走（"list"转 Long 失败）——排查链：错误体格式 → `Resolved [...]` 日志 → Controller 源码
