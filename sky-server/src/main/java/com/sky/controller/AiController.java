package com.sky.controller;

import com.sky.dto.AiRecommendDTO;
import com.sky.result.Result;
import com.sky.service.AiService;
import com.sky.vo.AiRecommendVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 能力接口
 * 路径以 /ai 开头，未被 JWT 拦截器覆盖，方便用 Postman 直接测试
 */
@RestController
@RequestMapping("/ai")
@Slf4j
public class AiController {

    @Autowired
    private AiService aiService;

    /**
     * AI 菜品推荐
     * POST /ai/recommend
     * {"message":"两个人吃，想吃不辣的，预算80以内"}
     */
    @PostMapping("/recommend")
    public Result<AiRecommendVO> recommend(@RequestBody AiRecommendDTO aiRecommendDTO) {
        log.info("AI 菜品推荐，顾客需求：{}", aiRecommendDTO.getMessage());

        if (!StringUtils.hasText(aiRecommendDTO.getMessage())) {
            return Result.error("请先说说您想吃什么");
        }

        return Result.success(aiService.recommend(aiRecommendDTO));
    }
}
