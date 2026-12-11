package com.skyagent.agent.engine;

import java.util.List;

/**
 * ReAct 引擎单次运行的完整返回结果：
 * 既包含给用户看的最终回复 reply，也包含步数、工具调用轨迹、耗时与 Token 消耗。
 */
public record AgentResult(
        String reply,
        int steps,
        boolean stoppedByMaxSteps,
        int totalPromptTokens,
        int totalCompletionTokens,
        int totalTokens,
        long totalCostMs,
        List<ToolExecutionRecord> toolExecutions
) {
}
