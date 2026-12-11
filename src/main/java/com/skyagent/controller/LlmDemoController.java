package com.skyagent.controller;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.skyagent.llm.DashScopeLlmClient;
import com.skyagent.llm.dto.ChatMessage;
import com.skyagent.llm.dto.ChatResponse;
import com.skyagent.llm.dto.ToolCall;
import com.skyagent.llm.dto.ToolDefinition;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 第 1 周第 1 步演示接口：
 * 1) /api/demo/chat      —— 验证百炼基础对话连通性
 * 2) /api/demo/tool-call —— 直观演示完整 2 轮 Tool Calling 协议往返
 */
@RestController
@RequestMapping("/api/demo")
public class LlmDemoController {

    private final DashScopeLlmClient llmClient;
    private final ObjectMapper objectMapper;

    public LlmDemoController(DashScopeLlmClient llmClient, ObjectMapper objectMapper) {
        this.llmClient = llmClient;
        this.objectMapper = objectMapper;
    }

    public record DemoPromptRequest(String message) {
    }

    /**
     * 示例 1：最简对话接口
     */
    @PostMapping("/chat")
    public Map<String, Object> chat(@RequestBody DemoPromptRequest req) {
        List<ChatMessage> messages = List.of(
                ChatMessage.system("你是苍穹外卖的智能点餐助手，回答简洁友好。"),
                ChatMessage.user(req.message())
        );

        ChatResponse response = llmClient.chat(messages);
        ChatResponse.Choice choice = response.firstChoice();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("model", response.model());
        result.put("finishReason", choice.finishReason());
        result.put("reply", choice.message().content());
        result.put("usage", response.usage());
        return result;
    }

    /**
     * 示例 2：手写体验完整 2 轮 Tool Calling 协议（第 2 步再抽象成 @AgentTool + ReAct 循环）
     */
    @PostMapping("/tool-call")
    public Map<String, Object> toolCall(@RequestBody DemoPromptRequest req) throws Exception {
        // 1. 定义工具（JSON Schema）
        ToolDefinition queryDishPriceTool = ToolDefinition.function(
                "query_dish_price",
                "根据菜品名称查询苍穹外卖菜单中的菜品价格和库存状态",
                Map.of(
                        "type", "object",
                        "properties", Map.of(
                                "dishName", Map.of(
                                        "type", "string",
                                        "description", "菜品名称，例如：水煮鱼、宫保鸡丁"
                                )
                        ),
                        "required", List.of("dishName")
                )
        );
        List<ToolDefinition> tools = List.of(queryDishPriceTool);

        // 2. 构造第 1 轮消息历史
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(ChatMessage.system("你是苍穹外卖点餐助手。查菜品价格必须调用工具，禁止编造价格。"));
        messages.add(ChatMessage.user(req.message()));

        // 3. 第 1 次请求大模型：让模型决定是否调用工具
        ChatResponse firstResponse = llmClient.chat(messages, tools);
        ChatMessage assistantMsg = firstResponse.firstChoice().message();

        Map<String, Object> trace = new LinkedHashMap<>();
        trace.put("round1FinishReason", firstResponse.firstChoice().finishReason());

        // 如果模型没有发起工具调用，直接返回回复
        if (!assistantMsg.hasToolCalls()) {
            trace.put("toolInvoked", false);
            trace.put("finalReply", assistantMsg.content());
            return trace;
        }

        // 4. 关键协议约定：必须把包含 tool_calls 的 assistant 消息原样放进上下文
        messages.add(assistantMsg);

        List<Map<String, Object>> executedTools = new ArrayList<>();
        for (ToolCall toolCall : assistantMsg.toolCalls()) {
            String toolName = toolCall.function().name();
            String rawArgs = toolCall.function().arguments();

            // 解析模型生成的 JSON 字符串参数
            Map<String, Object> args = objectMapper.readValue(rawArgs, new TypeReference<>() {
            });

            // 本地执行业务方法（当前先用内存 Mock，下一步接入真实 MyBatis + MySQL）
            String toolResultJson = executeMockTool(toolName, args);

            // 5. 关键协议约定：把工具结果封装成 role=tool 消息，并通过 tool_call_id 严格对齐
            messages.add(ChatMessage.tool(toolCall.id(), toolName, toolResultJson));

            executedTools.add(Map.of(
                    "toolCallId", toolCall.id(),
                    "toolName", toolName,
                    "arguments", args,
                    "result", toolResultJson
            ));
        }

        // 6. 第 2 次请求大模型：把工具观察结果交回模型，生成面向用户的最终自然语言回复
        ChatResponse secondResponse = llmClient.chat(messages, tools);

        trace.put("toolInvoked", true);
        trace.put("executedTools", executedTools);
        trace.put("round2FinishReason", secondResponse.firstChoice().finishReason());
        trace.put("finalReply", secondResponse.firstChoice().message().content());
        trace.put("round2Usage", secondResponse.usage());
        return trace;
    }

    private String executeMockTool(String toolName, Map<String, Object> args) throws Exception {
        if ("query_dish_price".equals(toolName)) {
            String dishName = String.valueOf(args.getOrDefault("dishName", ""));
            Map<String, Object> mockMenu = Map.of(
                    "水煮鱼", Map.of("dishName", "水煮鱼", "price", 68.0, "status", "在售", "spicy", "重辣"),
                    "宫保鸡丁", Map.of("dishName", "宫保鸡丁", "price", 38.0, "status", "在售", "spicy", "微辣"),
                    "番茄炒蛋", Map.of("dishName", "番茄炒蛋", "price", 22.0, "status", "已售罄", "spicy", "不辣")
            );
            Object found = mockMenu.get(dishName);
            if (found != null) {
                return objectMapper.writeValueAsString(found);
            }
            return objectMapper.writeValueAsString(Map.of(
                    "found", false,
                    "message", "菜单中未找到菜品：" + dishName
            ));
        }
        return objectMapper.writeValueAsString(Map.of("error", "未知工具：" + toolName));
    }
}
