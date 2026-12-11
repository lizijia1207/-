package com.skyagent.controller;

import com.skyagent.agent.engine.AgentEventListener;
import com.skyagent.agent.engine.AgentResult;
import com.skyagent.agent.engine.ReActAgentEngine;
import com.skyagent.agent.engine.ToolExecutionRecord;
import com.skyagent.agent.registry.ToolRegistry;
import com.skyagent.llm.dto.ToolDefinition;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Agent 正式对话入口（同步 JSON + SSE 流式推送）与工具自检接口。
 */
@RestController
@RequestMapping("/api/agent")
public class AgentController {

    private static final Logger log = LoggerFactory.getLogger(AgentController.class);

    private final ReActAgentEngine agentEngine;
    private final ToolRegistry toolRegistry;

    /**
     * 使用 Java 21 虚拟线程池异步执行 SSE 任务，避免长时间等待大模型 HTTP 响应占满 Tomcat 工作线程。
     */
    private final ExecutorService sseExecutor = Executors.newVirtualThreadPerTaskExecutor();

    public AgentController(ReActAgentEngine agentEngine, ToolRegistry toolRegistry) {
        this.agentEngine = agentEngine;
        this.toolRegistry = toolRegistry;
    }

    @PreDestroy
    public void shutdown() {
        sseExecutor.close();
    }

    public record AgentChatRequest(String message) {
    }

    /**
     * 同步对话接口：等待全部 ReAct 步骤完成后一次性返回 JSON。
     */
    @PostMapping("/chat")
    public AgentResult chat(@RequestBody AgentChatRequest request) {
        return agentEngine.run(request.message());
    }

    /**
     * 1.3.3 SSE 流式进度接口：实时推送每一步思考、工具调用、数据库返回和最终回答。
     */
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@RequestParam("message") String message) {
        // SSE 连接超时设为 3 分钟
        SseEmitter emitter = new SseEmitter(180_000L);

        sseExecutor.execute(() -> {
            try {
                agentEngine.run(message, new AgentEventListener() {
                    @Override
                    public void onStepStart(int step, int maxSteps) {
                        sendEvent(emitter, "step_start", Map.of(
                                "step", step,
                                "maxSteps", maxSteps
                        ));
                    }

                    @Override
                    public void onToolCallStart(int step, String toolCallId, String toolName, String arguments) {
                        sendEvent(emitter, "tool_start", Map.of(
                                "step", step,
                                "toolCallId", toolCallId,
                                "toolName", toolName,
                                "arguments", arguments != null ? arguments : "{}"
                        ));
                    }

                    @Override
                    public void onToolCallEnd(ToolExecutionRecord record) {
                        sendEvent(emitter, "tool_end", record);
                    }

                    @Override
                    public void onFinalResult(AgentResult result) {
                        sendEvent(emitter, "done", result);
                    }
                });
                emitter.complete();
            } catch (Exception e) {
                log.error("SSE 流式执行异常", e);
                sendEvent(emitter, "error", Map.of(
                        "message", e.getMessage() != null ? e.getMessage() : "服务内部错误"
                ));
                emitter.complete();
            }
        });

        return emitter;
    }

    /**
     * 查看启动后自动扫描注册的所有工具说明书。
     */
    @GetMapping("/tools")
    public List<ToolDefinition> listTools() {
        return toolRegistry.getToolDefinitions();
    }

    private void sendEvent(SseEmitter emitter, String eventName, Object data) {
        try {
            emitter.send(SseEmitter.event()
                    .name(eventName)
                    .data(data, MediaType.APPLICATION_JSON));
        } catch (IOException e) {
            log.debug("前端已断开 SSE 连接: {}", e.getMessage());
        }
    }
}
