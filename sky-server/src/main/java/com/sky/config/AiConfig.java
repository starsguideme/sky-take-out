package com.sky.config;

import com.sky.properties.AiProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

/**
 * 大模型 HTTP 客户端配置
 * 说明：RestTemplate 属于 spring-boot-starter-web 自带，无需引入任何新依赖
 */
@Slf4j
@Configuration
public class AiConfig {

    /**
     * 专门用于调用大模型的 RestTemplate
     * 单独定义 bean（不覆盖全局），保证超时参数只影响大模型调用
     */
    @Bean
    public RestTemplate aiRestTemplate(AiProperties aiProperties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(aiProperties.getConnectTimeout());
        factory.setReadTimeout(aiProperties.getReadTimeout());

        log.info("初始化大模型 RestTemplate：model={}, connectTimeout={}ms, readTimeout={}ms",
                aiProperties.getModel(),
                aiProperties.getConnectTimeout(),
                aiProperties.getReadTimeout());
        return new RestTemplate(factory);
    }
}
