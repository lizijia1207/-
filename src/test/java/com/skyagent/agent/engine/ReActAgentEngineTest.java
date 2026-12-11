package com.skyagent.agent.engine;

import com.skyagent.agent.registry.ToolRegistry;
import com.skyagent.llm.LlmClient;
import com.skyagent.llm.dto.ChatMessage;
import com.skyagent.llm.dto.ChatResponse;
import com.skyagent.llm.dto.ToolCall;
import com.skyagent.llm.dto.ToolDefinition;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 1.2.2 + 1.3.3 单元测试：离线验证 ReAct 引擎的核心行为（并行调真实数据库工具、异常自纠、熔断、SSE 事件回调顺序）。
 */
@SpringBootTest
@ActiveProfiles("test")
class ReActAgentEngineTest {

    @Autowired
    private ToolRegistry toolRegistry;

    private static class StubLlmClient implements LlmClient {
        private final Queue<ChatResponse> responses;
        private final boolean repeatLast;
        private ChatResponse lastResponse;

        StubLlmClient(boolean repeatLast, ChatResponse... responses) {
            this.repeatLast = repeatLast;
            this.responses = new ArrayDeque<>(List.of(responses));
        }

        @Override
        public ChatResponse chat(List<ChatMessage> messages) {
            return chat(messages, null);
        }

        @Override
        public ChatResponse chat(List<ChatMessage> messages, List<ToolDefinition> tools) {
            if (!responses.isEmpty()) {
                lastResponse = responses.poll();
                return lastResponse;
            }
            if (repeatLast && lastResponse != null) {
                return lastResponse;
            }
            throw new IllegalStateException("StubLlmClient 没有更多预设响应");
        }
    }

    @Test
    void shouldRunParallelToolCallsAndEmitSseLifecycleEvents() {
        ChatMessage step1Assistant = new ChatMessage(
                "assistant",
                "",
                List.of(
                        new ToolCall("call_1", "function", new ToolCall.FunctionCall("query_dish", "{\"dishName\":\"水煮鱼\"}")),
                        new ToolCall("call_2", "function", new ToolCall.FunctionCall("query_user_orders", "{\"userId\":1001,\"limit\":1}"))
                ),
                null,
                null
        );
        ChatResponse step1Resp = new ChatResponse(
                "resp-1", "qwen-plus",
                List.of(new ChatResponse.Choice(0, step1Assistant, "tool_calls")),
                new ChatResponse.Usage(100, 30, 130)
        );

        ChatResponse step2Resp = new ChatResponse(
                "resp-2", "qwen-plus",
                List.of(new ChatResponse.Choice(0, ChatMessage.assistant("水煮鱼 68 元，你最近的订单正在派送中。"), "stop")),
                new ChatResponse.Usage(220, 20, 240)
        );

        List<String> events = new ArrayList<>();
        ReActAgentEngine engine = new ReActAgentEngine(new StubLlmClient(false, step1Resp, step2Resp), toolRegistry, 6);
        AgentResult result = engine.run("水煮鱼多少钱，顺便看下我 1001 的订单", new AgentEventListener() {
            @Override
            public void onStepStart(int step, int maxSteps) {
                events.add("step_start:" + step);
            }

            @Override
            public void onToolCallStart(int step, String toolCallId, String toolName, String arguments) {
                events.add("tool_start:" + toolName);
            }

            @Override
            public void onToolCallEnd(ToolExecutionRecord record) {
                events.add("tool_end:" + record.toolName() + ":" + record.success());
            }

            @Override
            public void onFinalResult(AgentResult finalResult) {
                events.add("done");
            }
        });

        assertThat(result.stoppedByMaxSteps()).isFalse();
        assertThat(result.steps()).isEqualTo(2);
        assertThat(result.toolExecutions()).hasSize(2);
        assertThat(result.toolExecutions()).allMatch(ToolExecutionRecord::success);
        assertThat(result.totalTokens()).isEqualTo(370);
        assertThat(events).containsExactly(
                "step_start:1",
                "tool_start:query_dish",
                "tool_end:query_dish:true",
                "tool_start:query_user_orders",
                "tool_end:query_user_orders:true",
                "step_start:2",
                "done"
        );
    }

    @Test
    void shouldFeedToolErrorBackAndAllowModelSelfCorrection() {
        ChatMessage badCall = new ChatMessage(
                "assistant", "",
                List.of(new ToolCall("call_bad", "function", new ToolCall.FunctionCall("query_dish", "{}"))),
                null, null
        );
        ChatResponse step1Resp = new ChatResponse(
                "resp-1", "qwen-plus",
                List.of(new ChatResponse.Choice(0, badCall, "tool_calls")),
                new ChatResponse.Usage(80, 15, 95)
        );

        ChatMessage fixedCall = new ChatMessage(
                "assistant", "",
                List.of(new ToolCall("call_ok", "function", new ToolCall.FunctionCall("query_dish", "{\"dishName\":\"宫保鸡丁\"}"))),
                null, null
        );
        ChatResponse step2Resp = new ChatResponse(
                "resp-2", "qwen-plus",
                List.of(new ChatResponse.Choice(0, fixedCall, "tool_calls")),
                new ChatResponse.Usage(140, 20, 160)
        );

        ChatResponse step3Resp = new ChatResponse(
                "resp-3", "qwen-plus",
                List.of(new ChatResponse.Choice(0, ChatMessage.assistant("宫保鸡丁 38 元，微辣在售。"), "stop")),
                new ChatResponse.Usage(200, 15, 215)
        );

        ReActAgentEngine engine = new ReActAgentEngine(
                new StubLlmClient(false, step1Resp, step2Resp, step3Resp), toolRegistry, 6
        );
        AgentResult result = engine.run("宫保鸡丁多少钱");

        assertThat(result.stoppedByMaxSteps()).isFalse();
        assertThat(result.steps()).isEqualTo(3);
        assertThat(result.toolExecutions()).hasSize(2);
        assertThat(result.toolExecutions().get(0).success()).isFalse();
        assertThat(result.toolExecutions().get(1).success()).isTrue();
    }

    @Test
    void shouldCircuitBreakWhenMaxStepsExceeded() {
        ChatMessage endlessCall = new ChatMessage(
                "assistant", "",
                List.of(new ToolCall("call_loop", "function", new ToolCall.FunctionCall("query_dish", "{\"dishName\":\"水煮鱼\"}"))),
                null, null
        );
        ChatResponse loopResp = new ChatResponse(
                "resp-loop", "qwen-plus",
                List.of(new ChatResponse.Choice(0, endlessCall, "tool_calls")),
                new ChatResponse.Usage(50, 10, 60)
        );

        ReActAgentEngine engine = new ReActAgentEngine(new StubLlmClient(true, loopResp), toolRegistry, 3);
        AgentResult result = engine.run("测试死循环保护");

        assertThat(result.stoppedByMaxSteps()).isTrue();
        assertThat(result.steps()).isEqualTo(3);
        assertThat(result.toolExecutions()).hasSize(3);
    }
}
