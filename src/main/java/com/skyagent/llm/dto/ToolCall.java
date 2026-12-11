package com.skyagent.llm.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 模型返回的单个工具调用指令。
 * 注意：function.arguments 是 JSON 字符串，而非直接的 JSON 对象，调用方需使用 ObjectMapper 反序列化。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ToolCall(
        String id,
        String type,
        FunctionCall function
) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FunctionCall(
            String name,
            String arguments
    ) {
    }
}
