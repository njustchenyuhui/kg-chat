package com.example.service;

import com.example.agent.MainAgent;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class ChatService {

    private static final int CHUNK_SIZE = 12;        // 每个 SSE 内容块字符数
    private static final long CHUNK_DELAY_MS = 15;   // 块间延迟，模拟打字效果

    private final MainAgent mainAgent;
    private final CaseTimelineService caseTimelineService;
    private final ObjectMapper objectMapper;

    public ChatService(MainAgent mainAgent, CaseTimelineService caseTimelineService, ObjectMapper objectMapper) {
        this.mainAgent = mainAgent;
        this.caseTimelineService = caseTimelineService;
        this.objectMapper = objectMapper;
    }

    public void handleChat(String message, String sessionId, SseEmitter emitter) {
        // 未传 sessionId 则自动生成
        String sid = (sessionId == null || sessionId.trim().isEmpty()) ? UUID.randomUUID().toString() : sessionId;

        // Agent 使用非流式模型（DeepSeek 流式工具调用在 langchain4j 0.35.0 有兼容问题），
        // 后台线程先发"正在思考"状态，拿到完整回答后拆分思考过程与回答，分块推送，避免前端看起来卡住。
        new Thread(() -> {
            try {
                // 1. 立即发状态，告知正在处理
                emitter.send(SseEmitter.event()
                    .name("message")
                    .data("{\"type\":\"status\",\"content\":\"正在思考并检索知识图谱…\"}"));

                String answer = mainAgent.chat(sid, message);

                // 1.5 病例类问题：下发结构化事件，供前端渲染时间线图
                if (message != null && (message.contains("病例") || message.contains("案例")
                        || message.contains("时间线") || message.contains("教学案例"))) {
                    List<Map<String, Object>> events = caseTimelineService.timeline();
                    if (!events.isEmpty()) {
                        emitter.send(SseEmitter.event()
                            .name("message")
                            .data("{\"type\":\"caseEvents\",\"events\":" + objectMapper.writeValueAsString(events) + "}"));
                    }
                }

                // 2. 拆分思考过程（【思考过程】…【回答】…）
                String thinking = extractThinking(answer);
                String finalAnswer = stripThinking(answer);

                if (!thinking.isEmpty()) {
                    emitter.send(SseEmitter.event()
                        .name("message")
                        .data("{\"type\":\"thinking\",\"content\":" + jsonEscape(thinking) + "}"));
                }

                // 3. 分块推送回答
                for (String chunk : chunk(finalAnswer)) {
                    emitter.send(SseEmitter.event()
                        .name("message")
                        .data("{\"type\":\"content\",\"content\":" + jsonEscape(chunk) + "}"));
                    Thread.sleep(CHUNK_DELAY_MS);
                }
                emitter.send(SseEmitter.event()
                    .name("message")
                    .data("{\"type\":\"done\",\"sessionId\":\"" + sid + "\"}"));
                emitter.complete();
            } catch (Exception e) {
                try {
                    emitter.send(SseEmitter.event()
                        .name("message")
                        .data("{\"type\":\"error\",\"message\":" + jsonEscape(e.getMessage() == null ? "未知错误" : e.getMessage()) + "}"));
                    emitter.complete();
                } catch (IOException ex) {
                    emitter.completeWithError(ex);
                }
            }
        }).start();
    }

    private List<String> chunk(String text) {
        List<String> chunks = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return chunks;
        }
        for (int i = 0; i < text.length(); i += CHUNK_SIZE) {
            chunks.add(text.substring(i, Math.min(i + CHUNK_SIZE, text.length())));
        }
        return chunks;
    }

    /** 提取【思考过程】…【回答】之间的内容 */
    private String extractThinking(String answer) {
        int start = answer.indexOf("【思考过程】");
        int end = answer.indexOf("【回答】");
        if (start >= 0 && end > start) {
            return answer.substring(start + "【思考过程】".length(), end).trim();
        }
        return "";
    }

    /** 去掉思考过程，仅保留【回答】之后的内容；无标记则原样返回 */
    private String stripThinking(String answer) {
        int start = answer.indexOf("【思考过程】");
        int end = answer.indexOf("【回答】");
        if (start >= 0 && end > start) {
            return answer.substring(end + "【回答】".length()).trim();
        }
        return answer;
    }

    private String jsonEscape(String s) {
        // 简单的 JSON 字符串转义
        return "\"" + s.replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t") + "\"";
    }
}
