package com.sky.service;

public interface InventoryService {

    /** 扣减成功 */
    int STOCK_OK = 1;
    /** 库存不足（正常业务分支，提示用户即可） */
    int STOCK_NOT_ENOUGH = 0;
    /** 库存未初始化：Redis 里没有这个 key（同步没做 / key 被清）—— 属系统故障，要告警 */
    int STOCK_NOT_INIT = -1;
    /** 脚本执行异常（Redis 连接 / 超时等） */
    int STOCK_ERROR = -2;

    /**
     * 原子扣减库存（Lua 保证 check-and-decr 不可分割，不会超卖）
     * @return STOCK_OK / STOCK_NOT_ENOUGH / STOCK_NOT_INIT / STOCK_ERROR
     */
    int decrement(Long productId, int amount);
}
