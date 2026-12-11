package com.skyagent.llm.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * OpenAI 兼容协议 /chat/completions 请求体。
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ChatRequest(
        String model,
        List<ChatMessage> messages,
        List<ToolDefinition> tools,
        Double temperature
) {
}
