package com.sky.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 大模型（通义千问 / OpenAI 兼容接口）相关配置
 * 对应 application.yml 中的 sky.ai 前缀
 */
@Component
@ConfigurationProperties(prefix = "sky.ai")
@Data
public class AiProperties {

    /**
     * 阿里云百炼 API Key，形如 sk-xxxxxxxx
     * 建议通过环境变量注入，不要直接写进代码库
     */
    private String apiKey;

    /**
     * 接口地址：通义千问的 OpenAI 兼容模式
     */
    private String baseUrl;

    /**
     * 模型名称，例如 qwen-plus / qwen-turbo
     */
    private String model;

    /**
     * 建立连接的超时时间（毫秒）
     */
    private int connectTimeout;

    /**
     * 等待响应的超时时间（毫秒）
     * 大模型是"边想边说"，比普通接口慢得多，不能设太短
     */
    private int readTimeout;

    /**
     * 采样温度，0~1，越大回答越发散，越小越稳定
     */
    private double temperature;

    /**
     * 限制模型返回的最大 token 数
     */
    private int maxTokens;
}
