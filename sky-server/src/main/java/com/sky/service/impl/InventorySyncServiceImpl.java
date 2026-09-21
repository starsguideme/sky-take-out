package com.sky.service.impl;
import com.sky.RedisConstant.Constant;
import com.sky.entity.Dish;
import com.sky.mapper.DishMapper;
import com.sky.service.InventorySyncService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import java.util.List;

@Service
public class InventorySyncServiceImpl implements InventorySyncService {
    @Autowired
    private DishMapper dishMapper;
    @Autowired
    private StringRedisTemplate stringRedisTemplate;
    //填充缺失的库存数据
    @Override
    public int fillMissing(){
        //当缓存失效时
        List<Dish> dishes = dishMapper.listByCondition(null);
        int filled=0;
        for (Dish dish : dishes) {
            //得到数据库中菜品信息
           String key= Constant.STOCK_DISH+dish.getId();
           String value= String.valueOf(dish.getStock());
           //开始保存至缓存中
            Boolean isStocked= stringRedisTemplate.opsForValue().setIfAbsent(key,value);
          //如果存放进了数据，则代表数据已经缓存
          if(Boolean.TRUE.equals(isStocked))
          {
             filled++;
          }
        }
       return filled;
    }
    @Override
    public int initAll(){
        //当缓存失效时
        List<Dish> dishes = dishMapper.listByCondition(null);
        int count=0;
        for (Dish dish : dishes) {
            //得到数据库中菜品信息
            String key= Constant.STOCK_DISH+dish.getId();
            String value= String.valueOf(dish.getStock());
            //开始保存至缓存中
           stringRedisTemplate.opsForValue().set(key,value);
           count++;
        }
        return count;
    }
}

