package com.skyagent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.skyagent.llm.dto.ChatMessage;
import com.skyagent.llm.dto.ChatResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class SkyAgentApplicationTests {

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void contextLoads() {
        assertThat(objectMapper).isNotNull();
    }

    @Test
    void toolCallProtocolDeserializationWorks() throws Exception {
        String sampleResponse = """
                {
                  "id": "chatcmpl-test-001",
                  "model": "qwen-plus",
                  "choices": [
                    {
                      "index": 0,
                      "finish_reason": "tool_calls",
                      "message": {
                        "role": "assistant",
                        "content": "",
                        "tool_calls": [
                          {
                            "id": "call_abc123",
                            "type": "function",
                            "function": {
                              "name": "query_dish_price",
                              "arguments": "{\\"dishName\\":\\"水煮鱼\\"}"
                            }
                          }
                        ]
                      }
                    }
                  ],
                  "usage": {
                    "prompt_tokens": 120,
                    "completion_tokens": 25,
                    "total_tokens": 145
                  }
                }
                """;

        ChatResponse response = objectMapper.readValue(sampleResponse, ChatResponse.class);
        assertThat(response.firstChoice().finishReason()).isEqualTo("tool_calls");
        ChatMessage assistantMsg = response.firstChoice().message();
        assertThat(assistantMsg.hasToolCalls()).isTrue();
        assertThat(assistantMsg.toolCalls().get(0).id()).isEqualTo("call_abc123");
        assertThat(assistantMsg.toolCalls().get(0).function().name()).isEqualTo("query_dish_price");
        assertThat(assistantMsg.toolCalls().get(0).function().arguments()).contains("水煮鱼");

        // 验证 tool 消息序列化包含 tool_call_id
        ChatMessage toolMsg = ChatMessage.tool("call_abc123", "query_dish_price", "{\"price\":68.0}");
        String json = objectMapper.writeValueAsString(toolMsg);
        assertThat(json).contains("\"role\":\"tool\"");
        assertThat(json).contains("\"tool_call_id\":\"call_abc123\"");
    }
}
