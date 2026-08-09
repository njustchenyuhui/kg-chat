package com.example.config;

import com.example.agent.AgentTools;
import com.example.agent.MainAgent;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.service.AiServices;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration
public class LangChain4jConfig {

    private final DeepSeekProperties dsProps;

    public LangChain4jConfig(DeepSeekProperties dsProps) {
        this.dsProps = dsProps;
    }

    /**
     * 使用非流式模型驱动 Agent：
     * DeepSeek 会在同一次响应里同时返回 content 与 tool_calls，
     * langchain4j 0.35.0 的流式响应构建器在 content 非空时会把 tool_calls 丢弃（工具永远不执行）。
     * 非流式路径（InternalOpenAiHelper.aiMessageFrom）会正确合并 content + tool_calls，
     * 因此 Agent 改用非流式模型，流式效果由 ChatService 分块推送模拟。
     */
    @Bean
    OpenAiChatModel chatModel() {
        return OpenAiChatModel.builder()
            .baseUrl(dsProps.getBaseUrl())
            .apiKey(dsProps.getApiKey())
            .modelName(dsProps.getModel())
            .maxTokens(dsProps.getMaxTokens())
            .temperature(dsProps.getTemperature())
            .timeout(Duration.ofSeconds(dsProps.getReadTimeout()))
            .build();
    }

    @Bean
    MainAgent mainAgent(OpenAiChatModel chatModel, AgentTools tools) {
        return AiServices.builder(MainAgent.class)
            .chatLanguageModel(chatModel)
            .tools(tools)
            .chatMemoryProvider(memoryId -> MessageWindowChatMemory.withMaxMessages(20))
            .build();
    }
}
