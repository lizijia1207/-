package com.skyagent.agent.engine;

/**
 * 1.3.3 ReAct 引擎事件监听器：
 * 每当引擎进入下一步思考、开始调工具、拿到工具结果、或得出最终回答时回调，
 * 用于配合 SSE 实时把执行进度推送给前端页面（也方便后续扩展日志/链路追踪）。
 */
public interface AgentEventListener {

    AgentEventListener NOOP = new AgentEventListener() {
    };

    default void onStepStart(int step, int maxSteps) {
    }

    default void onToolCallStart(int step, String toolCallId, String toolName, String arguments) {
    }

    default void onToolCallEnd(ToolExecutionRecord record) {
    }

    default void onFinalResult(AgentResult result) {
    }
}
