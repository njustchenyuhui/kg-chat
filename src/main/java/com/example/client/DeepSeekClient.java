package com.example.client;

import com.example.config.DeepSeekProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Component
public class DeepSeekClient {

    private final DeepSeekProperties props;
    private final OkHttpClient httpClient;
    private final ObjectMapper objectMapper;

    public DeepSeekClient(DeepSeekProperties props, ObjectMapper objectMapper) {
        this.props = props;
        this.objectMapper = objectMapper;
        this.httpClient = new OkHttpClient.Builder()
            .connectTimeout(props.getConnectTimeout(), TimeUnit.SECONDS)
            .readTimeout(props.getReadTimeout(), TimeUnit.SECONDS)
            .build();
    }

    // ---- Vision API：图片 → 三元组 JSON ----

    /**
     * 调用 DeepSeek Vision API 解析图片，返回三元组 JSON 字符串
     * @param prompt 解析指令
     * @param imageBase64 图片的 Base64 编码（不含 data: 前缀）
     * @param mimeType 图片 MIME 类型（如 "image/png"）
     */
    public String parseImage(String prompt, String imageBase64, String mimeType) throws IOException {
        Map<String, Object> textPart = new LinkedHashMap<>();
        textPart.put("type", "text");
        textPart.put("text", prompt);

        Map<String, Object> imageUrlPart = new LinkedHashMap<>();
        imageUrlPart.put("url", "data:" + mimeType + ";base64," + imageBase64);

        Map<String, Object> imagePart = new LinkedHashMap<>();
        imagePart.put("type", "image_url");
        imagePart.put("image_url", imageUrlPart);

        Map<String, Object> userContent = new LinkedHashMap<>();
        userContent.put("role", "user");
        userContent.put("content", Arrays.asList(textPart, imagePart));

        Map<String, Object> responseFormat = new LinkedHashMap<>();
        responseFormat.put("type", "json_object");

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", hasText(props.getVisionModel()) ? props.getVisionModel() : props.getModel());
        body.put("messages", Collections.singletonList(userContent));
        body.put("response_format", responseFormat);
        body.put("max_tokens", props.getMaxTokens());
        body.put("temperature", 0.1);  // 低温度保证结构化输出稳定

        // 视觉解析：优先使用独立配置的视觉接口；未配置则回落默认接口
        String baseUrl = hasText(props.getVisionBaseUrl()) ? props.getVisionBaseUrl() : props.getBaseUrl();
        String apiKey = hasText(props.getVisionApiKey()) ? props.getVisionApiKey() : props.getApiKey();
        return executeRequest(body, baseUrl, apiKey);
    }

    // ---- Chat API：普通对话（非流式） ----

    /**
     * 普通对话，返回完整文本。用于 Tool 内部的 LLM 调用
     */
    public String chat(String systemPrompt, String userMessage) throws IOException {
        return chat(systemPrompt, userMessage, props.getMaxTokens());
    }

    /** 普通对话，可指定输出上限（用于大 JSON 抽取，如药敏聚合） */
    public String chat(String systemPrompt, String userMessage, int maxTokens) throws IOException {
        Map<String, String> system = new LinkedHashMap<>();
        system.put("role", "system");
        system.put("content", systemPrompt);

        Map<String, String> user = new LinkedHashMap<>();
        user.put("role", "user");
        user.put("content", userMessage);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", props.getModel());
        body.put("messages", Arrays.asList(system, user));
        body.put("max_tokens", maxTokens);
        body.put("temperature", props.getTemperature());

        return executeRequest(body);
    }

    // ---- 内部方法 ----

    private String executeRequest(Map<String, Object> body) throws IOException {
        return executeRequest(body, props.getBaseUrl(), props.getApiKey());
    }

    private String executeRequest(Map<String, Object> body, String baseUrl, String apiKey) throws IOException {
        String json = objectMapper.writeValueAsString(body);

        Request request = new Request.Builder()
            .url(baseUrl + "/chat/completions")
            .post(RequestBody.create(json, MediaType.parse("application/json")))
            .header("Authorization", "Bearer " + apiKey)
            .build();

        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("DeepSeek API error: " + response.code() + " " + response.body().string());
            }
            // 提取 choices[0].message.content
            Map<String, Object> respMap = objectMapper.readValue(response.body().string(), Map.class);
            List<Map<String, Object>> choices = (List<Map<String, Object>>) respMap.get("choices");
            Map<String, Object> message = (Map<String, Object>) choices.get(0).get("message");
            return (String) message.get("content");
        }
    }

    private boolean hasText(String s) {
        return s != null && !s.trim().isEmpty();
    }

    /** 是否配置了独立视觉接口 */
    public boolean hasVisionConfig() {
        return hasText(props.getVisionBaseUrl()) || hasText(props.getVisionModel());
    }
}
