package com.sky.service;

public interface InventorySyncService {

    //填充缺失的库存数据
    int fillMissing();

    int initAll();
}
