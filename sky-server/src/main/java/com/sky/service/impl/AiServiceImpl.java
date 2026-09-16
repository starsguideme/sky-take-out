package com.sky.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sky.constant.StatusConstant;
import com.sky.dto.AiRecommendDTO;
import com.sky.entity.Dish;
import com.sky.properties.AiProperties;
import com.sky.service.AiService;
import com.sky.service.DishService;
import com.sky.vo.AiRecommendVO;
import com.sky.vo.DishVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * AI 菜品推荐实现
 *
 * 核心链路：
 *   查在售菜品(MySQL) → 拼 Prompt → HTTP POST 大模型 → 解析 JSON → 返回给前端
 */
@Service
@Slf4j
public class AiServiceImpl implements AiService {

    /**
     * 【Prompt 设计】系统提示词：角色 + 约束 + 边界 + 输出要求
     * 这是"提示词工程"最直接的体现——把规则写死，把发挥空间留给模型
     */
    private static final String SYSTEM_PROMPT =
            "你是「武达餐厅」的点餐助手，负责根据顾客的需求，从下方【今日在售菜品】中推荐菜品。\n"
                    + "必须遵守以下规则：\n"
                    + "1. 只能推荐【今日在售菜品】里出现过的菜品，禁止编造菜名、价格和口味。\n"
                    + "2. 推荐 2~4 道菜，并说明推荐理由（口味、荤素搭配、是否在预算内）。\n"
                    + "3. 顾客若有预算、忌口（如不吃辣）、人数要求，必须优先满足。\n"
                    + "4. 若没有符合要求的菜品，如实说明，并推荐最接近的，不要硬凑。\n"
                    + "5. 用中文回答，150 字以内，语气亲切。";

    /**
     * 兜底文案：大模型不可用时也不能让接口 500，直接把异常兜住
     */
    private static final String FALLBACK_REPLY =
            "AI 点餐助手暂时忙不过来，请稍后再试～ 您也可以先看看店里的招牌菜。";

    /**
     * prompt 里最多塞多少道菜，防止菜品太多导致 token 爆炸、响应变慢
     */
    private static final int MAX_DISH_IN_PROMPT = 30;

    @Autowired
    private AiProperties aiProperties;

    @Autowired
    @Qualifier("aiRestTemplate")
    private RestTemplate aiRestTemplate;

    @Autowired
    private DishService dishService;

    @Autowired
    private ObjectMapper objectMapper;

    @Override
    public AiRecommendVO recommend(AiRecommendDTO aiRecommendDTO) {
        long start = System.currentTimeMillis();

        // 1. 从数据库拿"在售菜品"，作为大模型的唯一事实来源（避免模型瞎编）
        List<DishVO> dishes = listOnSaleDishes(aiRecommendDTO.getCategoryId());
        if (dishes.isEmpty()) {
            return AiRecommendVO.builder()
                    .reply("当前没有在售菜品，请稍后再来～")
                    .dishCount(0)
                    .model(aiProperties.getModel())
                    .costMillis(System.currentTimeMillis() - start)
                    .build();
        }

        // 2. 菜品列表 → 文本，拼进 system prompt
        String dishContext = buildDishContext(dishes);

        // 3. 调用大模型
        String reply = callModel(aiRecommendDTO.getMessage(), dishContext);

        long cost = System.currentTimeMillis() - start;
        log.info("AI 菜品推荐完成：菜品数={}, 耗时={}ms", dishes.size(), cost);

        return AiRecommendVO.builder()
                .reply(reply)
                .dishCount(dishes.size())
                .model(aiProperties.getModel())
                .costMillis(cost)
                .build();
    }

    /**
     * 查询在售菜品（起售状态）
     */
    private List<DishVO> listOnSaleDishes(Long categoryId) {
        Dish condition = new Dish();
        condition.setStatus(StatusConstant.ENABLE); // 只取起售中的菜品
        condition.setCategoryId(categoryId);        // 可为 null，Mapper 里用 <if> 动态拼接
        return dishService.listWithFlavor(condition);
    }

    /**
     * 把菜品列表拼成给模型看的文本
     * 带上口味，模型才能回答"不辣的"这类需求
     */
    private String buildDishContext(List<DishVO> dishes) {
        int limit = Math.min(dishes.size(), MAX_DISH_IN_PROMPT);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < limit; i++) {
            DishVO dish = dishes.get(i);
            sb.append(i + 1).append(". ").append(dish.getName());
            sb.append("（").append(dish.getPrice() == null ? "时价" : dish.getPrice() + "元").append("）");

            if (dish.getFlavors() != null && !dish.getFlavors().isEmpty()) {
                List<String> flavorTexts = new ArrayList<>();
                dish.getFlavors().forEach(flavor ->
                        flavorTexts.add(flavor.getName() + "-" + flavor.getValue()));
                sb.append("，可选口味：").append(String.join("、", flavorTexts));
            }
            sb.append("\n");
        }
        return sb.toString();
    }

    /**
     * 真正发 HTTP 请求的地方
     * 接口协议 = OpenAI 兼容格式（通义千问、DeepSeek、Kimi 都通用）
     */
    private String callModel(String userMessage, String dishContext) {
        if (!StringUtils.hasText(aiProperties.getApiKey())) {
            log.error("未配置 sky.ai.api-key，无法调用大模型");
            return FALLBACK_REPLY;
        }

        // ---------- 1. 组装请求体 ----------
        Map<String, Object> systemMessage = new LinkedHashMap<>();
        systemMessage.put("role", "system");
        systemMessage.put("content", SYSTEM_PROMPT + "\n\n【今日在售菜品】\n" + dishContext);

        Map<String, Object> userMsg = new LinkedHashMap<>();
        userMsg.put("role", "user");
        userMsg.put("content", userMessage);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", aiProperties.getModel());
        body.put("messages", List.of(systemMessage, userMsg));
        body.put("temperature", aiProperties.getTemperature());
        body.put("max_tokens", aiProperties.getMaxTokens());

        // ---------- 2. 组装请求头 ----------
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(aiProperties.getApiKey()); // Authorization: Bearer sk-xxx

        HttpEntity<Map<String, Object>> request = new HttpEntity<>(body, headers);

        // ---------- 3. 发请求 + 兜底 ----------
        try {
            ResponseEntity<String> response =
                    aiRestTemplate.postForEntity(aiProperties.getBaseUrl(), request, String.class);
            log.debug("大模型原始响应：{}", response.getBody());
            return parseContent(response.getBody());
        } catch (RestClientException e) {
            // 超时、断网、401 鉴权失败都会走到这里，统一兜住，不让接口 500
            log.error("调用大模型失败：{}", e.getMessage(), e);
            return FALLBACK_REPLY;
        }
    }

    /**
     * 解析响应：只取 choices[0].message.content
     */
    private String parseContent(String responseBody) {
        if (!StringUtils.hasText(responseBody)) {
            return FALLBACK_REPLY;
        }
        try {
            JsonNode root = objectMapper.readTree(responseBody);
            JsonNode content = root.path("choices").path(0).path("message").path("content");
            if (content.isMissingNode() || !StringUtils.hasText(content.asText())) {
                log.error("大模型响应结构异常：{}", responseBody);
                return FALLBACK_REPLY;
            }
            return content.asText();
        } catch (Exception e) {
            log.error("解析大模型响应失败：{}", responseBody, e);
            return FALLBACK_REPLY;
        }
    }
}
