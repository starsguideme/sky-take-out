package com.sky.controller.admin;

import com.sky.result.Result;
import com.sky.service.InventorySyncService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;


@RestController
@RequestMapping("/admin/inventory")
@Slf4j
public class InventorySyncController {
    @Autowired
    private InventorySyncService inventorySyncService;
    @PostMapping("/sync")
    public Result<Integer> sync(){
        int filled=inventorySyncService.fillMissing();
        log.info("库存同步完成，补了{}条",filled);
        return Result.success(filled);
    }
    @PostMapping("/init")
    public Result<Integer> init() {
        int count = inventorySyncService.initAll();
        log.info("库存数据初始化完成，覆盖了{}条", count);
        return Result.success(count);
    }
}
