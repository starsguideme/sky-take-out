-- ============================================================
-- 苍穹外卖 · SQL 优化答卷（留作面试展示材料）
-- 用途：T4 / T5 的索引设计 + EXPLAIN 优化前后对比
-- 判读只看四列：key（用了哪个索引）/ type / rows（扫多少行）/ Extra
-- 做法：贴优化前 EXPLAIN → 建索引 → 贴优化后 EXPLAIN → 写结论
-- ============================================================


-- ------------------------------------------------------------
-- T4 · 超时订单扫描（每分钟跑一次，曾积压 11 万条）
-- 原 SQL：
--   select * from orders
--   where order_time <= #{time} and status = #{pendingPayment}
--   limit 100
-- ------------------------------------------------------------

-- a) 建议索引（写清字段顺序）：


-- b) 为什么字段顺序不能反？反了会怎样？


-- c) 这条 SQL 还有别的问题吗？


-- 优化前 EXPLAIN
-- key =            type =            rows =            Extra =


-- 优化后 EXPLAIN
-- key =            type =            rows =            Extra =


-- ------------------------------------------------------------
-- T5 · 用户历史订单查询
-- 原 SQL：
--   select * from orders
--   where user_id = ? and status in (?, ?)
--   order by order_time desc
-- ------------------------------------------------------------

-- a) 建议索引：


-- b) in 会不会让 order by order_time 用不上索引？为什么？


-- c) 这条 SQL 有分页吗？用户翻到第 100 页会怎样？


-- ------------------------------------------------------------
-- T6 · 找茬：下面这段统计 SQL 有两处问题
--   select date(order_time) as date,
--          count(*) as order_count,
--          COUNT(CASE WHEN status = #{status} THEN 1 END) as turnover,
--          sum(CASE WHEN status = #{status} THEN 1 END)  as valid_order_count
--   from orders ...
-- ------------------------------------------------------------

-- a) 逻辑错在哪：


-- b) 性能问题在哪：

