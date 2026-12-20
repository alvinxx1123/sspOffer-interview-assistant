package com.interview.assistant.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.interview.assistant.capability.AlgorithmCapability;
import com.interview.assistant.config.PromptTemplates;
import com.interview.assistant.model.ActivatedSkillSet;
import com.interview.assistant.model.AgentToolResult;
import com.interview.assistant.model.StructuredAssistantReply;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tool-use assistant. Tool outputs are now structured JSON, and HTTP callers
 * receive a structured payload for deterministic frontend rendering.
 */
@Service
public class InterviewAgentWithToolsService {

    private final ChatLanguageModel chatModel;
    private final InterviewRetrievalTools interviewRetrievalTools;
    private final AlgorithmPracticeTools algorithmPracticeTools;
    private final CodeExecutionTools codeExecutionTools;
    private final AlgorithmCapability algorithmCapability;
    private final SkillActivationService skillActivationService;
    private final AgentRunTraceService traceService;
    private final ToolRegistryService toolRegistryService;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final Map<String, AssistantWithTools> assistantCache = new ConcurrentHashMap<>();

    public InterviewAgentWithToolsService(@Qualifier("interviewChatModel") ChatLanguageModel chatModel,
                                          InterviewRetrievalTools interviewRetrievalTools,
                                          AlgorithmPracticeTools algorithmPracticeTools,
                                          CodeExecutionTools codeExecutionTools,
                                          AlgorithmCapability algorithmCapability,
                                          SkillActivationService skillActivationService,
                                          AgentRunTraceService traceService,
                                          ToolRegistryService toolRegistryService) {
        this.chatModel = chatModel;
        this.interviewRetrievalTools = interviewRetrievalTools;
        this.algorithmPracticeTools = algorithmPracticeTools;
        this.codeExecutionTools = codeExecutionTools;
        this.algorithmCapability = algorithmCapability;
        this.skillActivationService = skillActivationService;
        this.traceService = traceService;
        this.toolRegistryService = toolRegistryService;
    }

    public interface AssistantWithTools {
        @SystemMessage("{{system}}")
        @UserMessage("{{message}}")
        String chat(@V("system") String system, @V("message") String message);
    }

    private AssistantWithTools getAssistant(ActivatedSkillSet skills) {
        return assistantCache.computeIfAbsent(skills.cacheKey(), key -> AiServices.builder(AssistantWithTools.class)
                .chatLanguageModel(chatModel)
                .tools(toolsFor(skills))
                .build());
    }

    public StructuredAssistantReply chat(String userMessage) {
        String traceId = UUID.randomUUID().toString();
        long start = System.currentTimeMillis();
        if (userMessage == null || userMessage.isBlank()) {
            AgentToolResult result = AgentToolResult.error(
                    "validation",
                    "请输入您的问题，例如：查一下字节后端的面经、给我一道中等难度的算法题、运行这段 Java 代码。"
            );
            traceService.record(traceId, "chat-with-tools", null, "assistant_with_tools",
                    "validation", userMessage, null, result.toJson(objectMapper),
                    "error", null, System.currentTimeMillis() - start);
            return StructuredAssistantReply.of(result.getMessage(), result, traceId);
        }

        String msg = userMessage.trim();
        ActivatedSkillSet skills = skillActivationService.activateForTools(msg);
        String requestJson = buildTraceRequest(msg, skills);
        try {
            if (skills.getToolScopes().contains(SkillActivationService.TOOL_SCOPE_CODE)) {
                String reply = "请在在线 IDE 中确认代码并点击运行。";
                return StructuredAssistantReply.of(reply, null, traceId);
            }
            if (isAlgorithmQuery(msg)) {
                AgentToolResult result = algorithmCapability.resolveQuestionRequest(msg);
                String reply = result.toDisplayText();
                traceService.record(traceId, "chat-with-tools", null, "assistant_with_tools",
                        "algorithm_direct", msg, requestJson, result.toJson(objectMapper),
                        result.getStatus(), null, System.currentTimeMillis() - start);
                return StructuredAssistantReply.of(reply.isBlank() ? result.getMessage() : reply, result, traceId);
            }

            String rawReply = getAssistant(skills).chat(buildSystemPrompt(skills), msg);
            traceService.record(traceId, "chat-with-tools", null, "assistant_with_tools",
                    "llm_tools", msg, requestJson, safeJson("reply", rawReply),
                    "ok", null, System.currentTimeMillis() - start);
            return StructuredAssistantReply.of(rawReply != null ? rawReply : "", null, traceId);
        } catch (Exception e) {
            traceService.record(traceId, "chat-with-tools", null, "assistant_with_tools",
                    "exception", msg, requestJson, null, "error",
                    e.getMessage(), System.currentTimeMillis() - start);
            throw e;
        }
    }

    private List<Object> toolsFor(ActivatedSkillSet skills) {
        List<Object> tools = new ArrayList<>();
        List<String> scopes = skills.getToolScopes();
        if (scopes.contains(SkillActivationService.TOOL_SCOPE_INTERVIEW)
                && toolRegistryService.canUseScope(SkillActivationService.TOOL_SCOPE_INTERVIEW, skills.getPermissions())) {
            tools.add(interviewRetrievalTools);
        }
        if (scopes.contains(SkillActivationService.TOOL_SCOPE_ALGORITHM)
                && toolRegistryService.canUseScope(SkillActivationService.TOOL_SCOPE_ALGORITHM, skills.getPermissions())) {
            tools.add(algorithmPracticeTools);
        }
        return tools;
    }

    private String buildSystemPrompt(ActivatedSkillSet skills) {
        StringBuilder sb = new StringBuilder(PromptTemplates.TOOLS_ASSISTANT_SYSTEM);
        sb.append("\n\n当前激活 Skills：").append(String.join(", ", skills.getSkillIds()));
        sb.append("\n当前可用 tool scopes：").append(String.join(", ", skills.getToolScopes()));
        sb.append("\n当前只允许调用已激活 scope 对应的工具；如果某类工具未激活，请直接回答可做的部分或说明需要换一种问法。");
        if (!skills.getPromptAddendum().isBlank()) {
            sb.append("\n\n【激活 Skill 补充规则】\n").append(skills.getPromptAddendum());
        }
        return sb.toString();
    }

    private String buildTraceRequest(String message, ActivatedSkillSet skills) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("message", message);
        request.put("activatedSkillIds", skills.getSkillIds());
        request.put("toolScopes", skills.getToolScopes());
        request.put("permissions", skills.getPermissions());
        request.put("reasons", skills.getReasons());
        return safeJson(request);
    }

    private boolean isAlgorithmQuery(String message) {
        if (message == null || message.isBlank()) return false;
        String m = message.trim().replaceAll("\\s+", " ");
        if (m.length() <= 25 && (m.contains("算法题") || m.contains("一道题"))) return true;
        return m.matches(".*(给|来|推荐).*(算法题|一道题|题目).*")
                || m.matches(".*(一道|来道).*题.*")
                || m.contains("算法题")
                || m.contains("一道算法题");
    }

    private String safeJson(String key, String value) {
        return safeJson(java.util.Map.of(key, value != null ? value : ""));
    }

    private String safeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return "{}";
        }
    }
}
