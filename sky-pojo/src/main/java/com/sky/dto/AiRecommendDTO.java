package com.sky.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * AI 菜品推荐 - 请求参数
 */
@Data
public class AiRecommendDTO implements Serializable {

    /**
     * 顾客的需求描述，例如："两个人吃，想吃不辣的，有荤有素，预算 80 以内"
     */
    private String message;

    /**
     * 可选：限定菜品分类 id，为空表示全部分类
     */
    private Long categoryId;
}
