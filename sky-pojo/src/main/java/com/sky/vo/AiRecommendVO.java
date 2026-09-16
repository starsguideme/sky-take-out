package com.sky.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * AI 菜品推荐 - 返回结果
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiRecommendVO implements Serializable {

    /**
     * 大模型给出的推荐文案
     */
    private String reply;

    /**
     * 本次喂给模型的在售菜品数量（用于观察 prompt 规模）
     */
    private int dishCount;

    /**
     * 实际调用的模型名称
     */
    private String model;

    /**
     * 端到端耗时（毫秒），面试时可以拿来讲"性能优化"
     */
    private long costMillis;
}
