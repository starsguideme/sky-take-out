package com.sky.Task;
import com.sky.RedisConstant.Constant;
import com.sky.constant.StatusConstant;
import com.sky.entity.Category;
import com.sky.entity.Dish;
import com.sky.mapper.CategoryMapper;
import com.sky.mapper.UserMapper;
import com.sky.mapper.UserOrderMapper;
import com.sky.service.DishService;
import com.sky.service.InventorySyncService;
import com.sky.vo.DishVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * 自定义定时任务
 */
@Component
@Slf4j
public class MyTask {
    
    @Autowired
    private RedisTemplate redisTemplate;
    @Autowired
    private CategoryMapper categoryMapper;
    @Autowired
    private UserMapper userMapper;
    @Autowired
    private UserOrderMapper userOrderMapper;
    @Autowired
    private DishService dishService;
    @Autowired
    private InventorySyncService inventorySyncService;

    @Scheduled(cron = "0 0 1 * * ?")//指定任务的执行时间
    public void executeTask() {
        log.info("开始执行定时任务:{}",new Date());
    }

    /**
     * 库存同步兜底：把 Redis 中缺失的库存 key 补回来（只补缺失，setIfAbsent 不会覆盖已有值）
     * 触发场景：Redis 宕机 / 缓存被清 / 新菜品入库后缓存未初始化
     * 频率：每小时一次 —— 该操作只补缺失、代价极低
     */
    @Scheduled(cron = "0 0 * * * ?")
    public void inventorySyncTask() {
        int filled = inventorySyncService.fillMissing();
        if (filled > 0) {
            log.info("库存同步兜底：本次补了 {} 条", filled);
        }
    }
    
    // TODO: 【缓存预热】每天凌晨 3 点执行
    // 练习目标：系统启动时预加载热点数据到 Redis
    // 步骤：
    // 1. 查询所有启用的分类
    // 2. 查询每个分类下的热门菜品（前 10 个）
    // 3. 写入 Redis 缓存，设置 2 小时过期
    // 提示：使用 redisTemplate.opsForValue().set(key, value, timeout, TimeUnit)
     @Scheduled(cron = "0 0 3 * * ?")
     public void cachePreheat() {
        //1. 开始查询数据
         List<Category> categories =categoryMapper.list(null);
         //数据为空则说明没有任何数据,直接返回空数据即可
         if(categories==null||categories.isEmpty()) {
             log.info("缓存预热结束：没有启用的分类");
             return;
         }
         //2. 查询链表中的内容，如果此时的菜品的分类ID不为1(1是启用状态)则跳过
         int count=0;
         for(Category category:categories)
         {
             if(!Integer.valueOf(1).equals(category.getType()))
                 continue;
             //3. 此时链表中一定会有已启用的数据，记录其id与当前是否已启用的状态
             Dish condition=new Dish();
             condition.setCategoryId(category.getId());
             //只取起售中的菜品，与 DishController 保持一致
             condition.setStatus(StatusConstant.ENABLE);
             //然后封装进一个链表中
             List<DishVO> dishes = dishService.listWithFlavor(condition);
             //记录下缓存菜品的启用id，并为其设置一个过期时间
             String key=Constant.DISH+category.getId();
             redisTemplate.opsForValue().set(key,dishes,12,TimeUnit.HOURS);
             count++;
             log.info("预热完成: key={}, size={}", key, dishes.size());
         }
         log.info("缓存预热结束，共预热 {} 个分类", count);
     }
    
    // TODO: 【销量排行榜】每小时执行一次
    // 练习目标：统计菜品销量排行榜，使用 Redis ZSET
    // 步骤：
    // 1. 查询今日各菜品销量
    // 2. 使用 ZSET 存储排行榜
    // 3. key: ranking:dish_sales:{date}
    // 4. score: 销量，value: 菜品ID
    // 5. 设置过期时间 7 天
    // 提示：使用 redisTemplate.opsForZSet().add() 和 incrementScore()
    // @Scheduled(cron = "0 0 * * * ?")
    // public void updateSalesRanking() {
    //     log.info("开始更新销量排行榜...");
    //     // TODO: 实现排行榜统计
    //     // LocalDate today = LocalDate.now();
    //     // String key = "ranking:dish_sales:" + today;
    //     // List<GoodsSalesDTO> salesList = orderMapper.getSalesRanking(today);
    //     // for (GoodsSalesDTO dto : salesList) {
    //     //     redisTemplate.opsForZSet().add(key, dto.getDishId().toString(), dto.getNumber());
    //     // }
    //     // redisTemplate.expire(key, 7, TimeUnit.DAYS);
    // }
    
    // TODO: 【数据清理】每天凌晨 2 点执行
    // 练习目标：清理过期的 Redis 数据，释放内存
    // 步骤：
    // 1. 清理过期的验证码
    // 2. 清理过期的限流数据
    // 3. 清理过期的临时订单
    // 提示：设置合理的 key 过期时间，或使用 DEL 命令手动清理
    @Scheduled(cron = "0 */5 * * * *")
     public void cleanExpiredData() {
         log.info("开始清理过期数据...");
         // TODO: 实现数据清理逻辑
         //记录删除了多少个脏缓存
         int deletedCount=0;
         //先将数据库中的数据分装进内存中，然后再从内存中进行数据的比对，删除脏缓存
         Set<Long>validCategory= categoryMapper.listEnableIds();
         //从数据库中进行字段扫描匹配，查出已经不存在的缓存数据，将其从内存中删除
         ScanOptions scanOptions = ScanOptions.scanOptions().match("dish_*").count(100).build();
         //使用迭代器进行循环扫描判断数据库中的数据，因为是分批的，所以不会产生任何的内存溢出问题
         try(Cursor<String>cursor=redisTemplate.scan(scanOptions))
         {
             while(cursor.hasNext())
             {
                 //数据库中的key 与内存中的启用分类名单比对
                 String key=cursor.next();
                 //获取该缓存数据的分类id
                 Long categoryId=Long.parseLong(key.substring(key.indexOf("_")+1));
                 //如果数据库中的数据与内存中的数据不一致，则说明内存中的缓存已经是脏缓存，需要删除
                 if(!validCategory.contains(categoryId))
                 {
                     redisTemplate.delete(key);
                     deletedCount++;
                     log.info("删除脏缓存:{}",key);
                 }

             }
             log.info("清理过期数据完成,共删除{}个脏缓存",deletedCount);
         }
         catch (Exception e)
         {
             log.error("清理过期数据失败:{}",e);
         }
        finally {
            log.info("删除方法程序执行完毕");
         }
    }
    
    // TODO: 【数据统计】每天凌晨 4 点执行
    // 练习目标：汇总昨日营业数据并缓存
    // 步骤：
    // 1. 查询昨日营业额、订单数、用户数
    // 2. 缓存到 Redis
    // 3. key: stats:daily:{date}
    // 提示：使用 Hash 结构存储多个统计指标
    @Scheduled(cron="0 0 4 * * *")
    public void aggregateDailyStats(){
        try {
            log.info("开始汇总昨日营业数据...");
            //获取到昨天的信息
            LocalDate yesterday=LocalDate.now().minusDays(1);
            LocalDateTime beginTime=LocalDateTime.of(yesterday, LocalTime.MIN);
            LocalDateTime endTime=LocalDateTime.of(yesterday,LocalTime.MAX);
            //开始计算昨天一天的数据
            Map<String,Object>orderStats=userOrderMapper.getHourlyStatus(beginTime,endTime);
            Integer newUser= userMapper.countNewUser(beginTime,endTime);
            //用哈希表记录下用户的信息
            String key= Constant.STATS_DAILY+yesterday;
            Map<String,Object>data=new HashMap<>();
            data.put("turnover",orderStats.get("turnover"));
            data.put("orderCount",orderStats.get("orderCount"));
            data.put("validOrderCount",orderStats.get("validOrderCount"));
            data.put("avgPrice",orderStats.get("avgPrice"));
            data.put("newUsers",newUser);
            //将新增用户的数据放入到内存中，并为其设置过期时间
            redisTemplate.opsForHash().putAll(key,data);
            redisTemplate.expire(key,30,TimeUnit.DAYS);
            //打印出昨天的数据
            log.info("昨日({})营业数据汇总完成：{}", yesterday, data);
        } catch (Exception e) {
           log.error("汇总数据失败",e);
        }
    }
    
    // TODO: 【在线用户统计】每 5 分钟执行一次
    // 练习目标：统计当前在线用户数
    // 步骤：
    // 1. 使用 ZSET 存储用户最后活跃时间
    // 2. key: online:users
    // 3. score: 最后活跃时间戳
    // 4. value: 用户ID
    // 5. 移除超过 30 分钟未活跃的用户
    // 提示：使用 removeRangeByScore 清理过期用户
    @Scheduled(cron = "0 */5 * * * ?")
     public void countOnlineUsers() {
         log.info("统计在线用户...");
         // TODO: 实现在线用户统计
        //得到30分钟前的用户活跃状态戳
       Long expireTime= System.currentTimeMillis()-30*60*1000;
       //删除超过30分钟未活跃的用户
       redisTemplate.opsForZSet().removeRangeByScore("online:users", 0, expireTime);
       Long count=redisTemplate.opsForZSet().zCard("online:users");
       log.info("当前在线用户数:{}",count);
     }
}
