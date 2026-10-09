package com.sky.controller;

import com.sky.constant.StatusConstant;
import com.sky.entity.Dish;
import com.sky.result.Result;
import com.sky.service.DishService;
import com.sky.vo.DishVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/internal/dish")
public class InternalDishController {

    @Autowired
    private DishService dishService;
    @Value("${sky.internal-key}") private String internalKey;

    @GetMapping("/list")
    public Result<List<DishVO>> list(@RequestParam(required = false) Long categoryId,
                                     @RequestHeader("X-Internal-Key") String key) {
        if (!internalKey.equals(key)) return Result.error("unauthorized");
        Dish c = new Dish();
        c.setCategoryId(categoryId);
        c.setStatus(StatusConstant.ENABLE);       // 只给在售的
        return Result.success(dishService.listWithFlavor(c));
    }
}

