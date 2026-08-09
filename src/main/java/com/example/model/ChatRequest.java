package com.example.model;

public class ChatRequest {
    private String message;    // 用户消息
    private String sessionId;  // 会话 ID（可选，不传则自动生成）

    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }

    public String getSessionId() { return sessionId; }
    public void setSessionId(String sessionId) { this.sessionId = sessionId; }
}
