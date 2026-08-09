package com.example.controller;

import com.example.service.ChatHistoryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 对话历史接口。
 */
@RestController
@RequestMapping("/api/chat/history")
public class ChatHistoryController {

    private final ChatHistoryService service;

    public ChatHistoryController(ChatHistoryService service) {
        this.service = service;
    }

    @GetMapping
    public List<Map<String, Object>> messages(@RequestParam("sessionId") String sessionId) {
        return service.listMessages(sessionId);
    }

    @GetMapping("/sessions")
    public List<Map<String, Object>> sessions() {
        return service.listSessions();
    }

    @PostMapping
    public Map<String, Object> save(@RequestBody Map<String, String> body) {
        service.saveMessage(body.get("sessionId"), body.get("role"), body.get("content"));
        return Collections.singletonMap("ok", true);
    }
}
