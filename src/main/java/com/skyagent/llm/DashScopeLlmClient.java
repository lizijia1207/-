package com.skyagent.llm;

import com.skyagent.config.LlmProperties;
import com.skyagent.llm.dto.ChatMessage;
import com.skyagent.llm.dto.ChatRequest;
import com.skyagent.llm.dto.ChatResponse;
import com.skyagent.llm.dto.ToolDefinition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.util.List;

/**
 * 阿里云百炼大模型客户端（基于 OpenAI 兼容协议）。
 */
@Component
public class DashScopeLlmClient implements LlmClient {

    private static final Logger log = LoggerFactory.getLogger(DashScopeLlmClient.class);

    private final RestClient llmRestClient;
    private final LlmProperties properties;

    public DashScopeLlmClient(RestClient llmRestClient, LlmProperties properties) {
        this.llmRestClient = llmRestClient;
        this.properties = properties;
    }

    public ChatResponse chat(List<ChatMessage> messages) {
        return chat(messages, null);
    }

    public ChatResponse chat(List<ChatMessage> messages, List<ToolDefinition> tools) {
        if (!StringUtils.hasText(properties.apiKey())) {
            throw new IllegalStateException(
                    "未检测到 DASHSCOPE_API_KEY 环境变量，请先配置阿里云百炼 API Key 后再启动或请求。"
            );
        }

        ChatRequest request = new ChatRequest(
                properties.model(),
                messages,
                tools,
                properties.temperature()
        );

        long startMs = System.currentTimeMillis();
        ChatResponse response = llmRestClient.post()
                .uri("/chat/completions")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.apiKey())
                .body(request)
                .retrieve()
                .body(ChatResponse.class);

        long costMs = System.currentTimeMillis() - startMs;
        if (response != null && response.usage() != null) {
            log.debug("LLM 调用完成: model={}, finishReason={}, tokens(in={}, out={}, total={}), cost={}ms",
                    response.model(),
                    response.firstChoice().finishReason(),
                    response.usage().promptTokens(),
                    response.usage().completionTokens(),
                    response.usage().totalTokens(),
                    costMs);
        }
        return response;
    }
}
