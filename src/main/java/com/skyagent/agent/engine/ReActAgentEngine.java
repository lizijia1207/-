package com.skyagent.agent.engine;

import com.skyagent.agent.registry.ToolExecutionOutcome;
import com.skyagent.agent.registry.ToolRegistry;
import com.skyagent.llm.LlmClient;
import com.skyagent.llm.dto.ChatMessage;
import com.skyagent.llm.dto.ChatResponse;
import com.skyagent.llm.dto.ToolCall;
import com.skyagent.llm.dto.ToolDefinition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 1.2.2 + 1.3.3 核心：手写通用 ReAct 循环引擎（支持同步返回与 SSE 实时事件回调）。
 */
@Service
public class ReActAgentEngine {

    private static final Logger log = LoggerFactory.getLogger(ReActAgentEngine.class);

    private static final String DEFAULT_SYSTEM_PROMPT = """
            你是苍穹外卖的智能点餐与客服助手。
            请严格遵守以下规则：
            1. 查询菜品价格、分类、辣度、库存或查询订单状态时，必须调用对应工具，严禁凭空编造数据。
            2. 如果用户的需求涉及多个条件或多个查询（例如同时查订单和推荐菜品），可以分步或并行调用多个工具后再汇总回答。
            3. 如果工具返回错误或未找到数据，请根据错误信息尝试调整参数重试，或如实礼貌地告知用户。
            4. 最终回复请简洁、准确、友好，使用中文。
            """;

    private final LlmClient llmClient;
    private final ToolRegistry toolRegistry;
    private final int maxSteps;

    public ReActAgentEngine(
            LlmClient llmClient,
            ToolRegistry toolRegistry,
            @Value("${sky.agent.max-steps:6}") int maxSteps
    ) {
        this.llmClient = llmClient;
        this.toolRegistry = toolRegistry;
        this.maxSteps = Math.max(1, maxSteps);
    }

    /**
     * 同步运行入口（不关心中间进度事件时调用）。
     */
    public AgentResult run(String userMessage) {
        return run(userMessage, AgentEventListener.NOOP);
    }

    /**
     * 带事件回调的运行入口（供 SSE 实时推送每一步思考与工具调用进度）。
     */
    public AgentResult run(String userMessage, AgentEventListener listener) {
        AgentEventListener eventListener = (listener != null) ? listener : AgentEventListener.NOOP;
        long startTimeMs = System.currentTimeMillis();

        List<ChatMessage> messages = new ArrayList<>();
        messages.add(ChatMessage.system(DEFAULT_SYSTEM_PROMPT));
        messages.add(ChatMessage.user(userMessage));

        List<ToolDefinition> tools = toolRegistry.getToolDefinitions();
        List<ToolExecutionRecord> toolExecutions = new ArrayList<>();

        int totalPromptTokens = 0;
        int totalCompletionTokens = 0;
        int totalTokens = 0;

        for (int step = 1; step <= maxSteps; step++) {
            log.debug("ReAct 第 {}/{} 步开始，当前上下文消息数={}", step, maxSteps, messages.size());
            eventListener.onStepStart(step, maxSteps);

            ChatResponse response = llmClient.chat(messages, tools);
            if (response.usage() != null) {
                totalPromptTokens += safeInt(response.usage().promptTokens());
                totalCompletionTokens += safeInt(response.usage().completionTokens());
                totalTokens += safeInt(response.usage().totalTokens());
            }

            ChatMessage assistantMsg = response.firstChoice().message();

            // 终止条件：大模型没有发起工具调用，说明已经得出最终答案
            if (!assistantMsg.hasToolCalls()) {
                long totalCostMs = System.currentTimeMillis() - startTimeMs;
                log.info("ReAct 正常结束: steps={}, toolCalls={}, totalTokens={}, cost={}ms",
                        step, toolExecutions.size(), totalTokens, totalCostMs);
                AgentResult result = new AgentResult(
                        assistantMsg.content(),
                        step,
                        false,
                        totalPromptTokens,
                        totalCompletionTokens,
                        totalTokens,
                        totalCostMs,
                        List.copyOf(toolExecutions)
                );
                eventListener.onFinalResult(result);
                return result;
            }

            // 必须先把带 tool_calls 的 assistant 消息原样放进上下文
            messages.add(assistantMsg);

            // 依次执行模型请求的每一个工具（天然支持单轮并行调用多个工具）
            for (ToolCall toolCall : assistantMsg.toolCalls()) {
                String toolName = toolCall.function().name();
                String rawArgs = toolCall.function().arguments();

                eventListener.onToolCallStart(step, toolCall.id(), toolName, rawArgs);

                long toolStart = System.currentTimeMillis();
                ToolExecutionOutcome outcome = toolRegistry.execute(toolName, rawArgs);
                long toolCostMs = System.currentTimeMillis() - toolStart;

                ToolExecutionRecord record = new ToolExecutionRecord(
                        step,
                        toolCall.id(),
                        toolName,
                        rawArgs,
                        outcome.outputJson(),
                        outcome.success(),
                        toolCostMs
                );
                toolExecutions.add(record);
                eventListener.onToolCallEnd(record);

                log.debug("ReAct 第 {} 步执行工具 [{}]: success={}, cost={}ms, args={}",
                        step, toolName, outcome.success(), toolCostMs, rawArgs);

                // 把工具结果（成功数据或错误 JSON）按 tool_call_id 配对放回上下文，作为下一轮的观察依据
                messages.add(ChatMessage.tool(toolCall.id(), toolName, outcome.outputJson()));
            }
        }

        // 安全熔断：超过 maxSteps 仍未收敛，强制退出防止死循环
        long totalCostMs = System.currentTimeMillis() - startTimeMs;
        log.warn("ReAct 达到最大步数限制 ({}) 触发熔断: toolCalls={}, totalTokens={}, cost={}ms",
                maxSteps, toolExecutions.size(), totalTokens, totalCostMs);
        AgentResult fallback = new AgentResult(
                "抱歉，本次处理步骤过多未能直接得出结论，请尝试把问题拆小一点再问我。",
                maxSteps,
                true,
                totalPromptTokens,
                totalCompletionTokens,
                totalTokens,
                totalCostMs,
                List.copyOf(toolExecutions)
        );
        eventListener.onFinalResult(fallback);
        return fallback;
    }

    private int safeInt(Integer value) {
        return value == null ? 0 : value;
    }
}
