package com.sky.controller;

import com.sky.dto.OrdersPageQueryDTO;
import com.sky.result.PageResult;
import com.sky.result.Result;
import com.sky.service.UserOrderService;
import com.sky.vo.OrderVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 内部订单接口——供 AI agent（springai-sandbox）调用
 * 信任模型与 InternalDishController 一致：X-Internal-Key 静态密钥，不走 JWT
 * 只读查询；手机号脱敏（包 18 护栏的前菜：敏感字段不出内网明文）
 */
@RestController
@RequestMapping("/internal/order")
public class InternalOrderController {

    @Autowired
    private UserOrderService userOrderService;
    @Value("${sky.internal-key}") private String internalKey;

    @GetMapping("/list")
    @SuppressWarnings("unchecked")
    public Result<List<OrderVO>> list(@RequestParam(required = false) Integer status,
                                      @RequestParam(required = false) String number,
                                      @RequestParam(defaultValue = "10") Integer limit,
                                      @RequestHeader("X-Internal-Key") String key) {
        if (!internalKey.equals(key)) return Result.error("unauthorized");

        OrdersPageQueryDTO dto = new OrdersPageQueryDTO();
        dto.setPage(1);
        dto.setPageSize(Math.min(limit != null ? limit : 10, 20));   // 单次最多 20 条，防拖库
        dto.setStatus(status);
        dto.setNumber(number);

        PageResult page = userOrderService.conditionSearch(dto);
        List<OrderVO> list = (List<OrderVO>) page.getRecords();

        // 手机号脱敏：138****1234
        for (OrderVO o : list) {
            if (o.getPhone() != null && o.getPhone().length() >= 8) {
                o.setPhone(o.getPhone().substring(0, 3) + "****"
                        + o.getPhone().substring(o.getPhone().length() - 4));
            }
        }
        return Result.success(list);
    }
}
