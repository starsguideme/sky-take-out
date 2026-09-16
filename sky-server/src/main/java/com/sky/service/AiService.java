package com.sky.service;

import com.sky.dto.AiRecommendDTO;
import com.sky.vo.AiRecommendVO;

/**
 * AI 能力相关业务接口
 */
public interface AiService {

    /**
     * 根据顾客的自然语言需求，结合在售菜品，给出推荐
     *
     * @param aiRecommendDTO 顾客需求
     * @return 推荐结果
     */
    AiRecommendVO recommend(AiRecommendDTO aiRecommendDTO);
}
