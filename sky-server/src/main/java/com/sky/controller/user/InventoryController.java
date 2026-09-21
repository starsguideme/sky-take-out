package com.sky.controller.user;

import com.sky.result.Result;
import com.sky.service.InventoryService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 简单库存扣减接口（使用 Redis Lua 原子扣减）
 */
@RestController
@RequestMapping("/user/inventory")
public class InventoryController {

    @Autowired
    private InventoryService inventoryService;

    @PostMapping("/decrement")
    public Result<Boolean> decrement(@RequestBody Map<String, Object> body){
        Long productId = Long.valueOf(body.get("productId").toString());
        Integer amount = Integer.valueOf(body.get("amount").toString());
        if(productId==null)return Result.error("产品信息为空");
        if(amount==null)return Result.error("不能使用空数据");
        int code = inventoryService.decrement(productId, amount);
        switch (code) {
            case InventoryService.STOCK_OK:
                return Result.success(true);
            case InventoryService.STOCK_NOT_ENOUGH:
                // 正常业务分支：提示用户即可
                return Result.error("库存不足");
            case InventoryService.STOCK_NOT_INIT:
                // 系统故障：Redis 里没有这个 key —— 说明同步没做 / key 被清空，需要告警
                return Result.error("库存未初始化，请先执行库存同步");
            default:
                return Result.error("库存服务异常");
        }
    }
}
