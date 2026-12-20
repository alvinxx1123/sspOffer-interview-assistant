package com.interview.assistant.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interview.assistant.entity.AgentRunContextEntity;
import com.interview.assistant.entity.AgentRunContextEntity.ApprovalStatus;
import com.interview.assistant.model.AgentRuntimeOptions;
import com.interview.assistant.model.AgentRunState;
import com.interview.assistant.model.AgentStateGraph;
import com.interview.assistant.model.AgentStep;
import com.interview.assistant.model.Checkpoint;
import com.interview.assistant.model.InterviewPlan;
import com.interview.assistant.model.InterviewPlan.QuestionPlanItem;
import com.interview.assistant.model.InterviewRetrievalResult;
import com.interview.assistant.model.InterviewState;
import com.interview.assistant.model.InterviewState.Mode;
import com.interview.assistant.model.InterviewState.UserIntent;
import com.interview.assistant.model.InterviewTurnAssessment;
import com.interview.assistant.model.ContextBudgetResult;
import com.interview.assistant.model.StepResult;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ChatMessageDeserializer;
import dev.langchain4j.data.message.ChatMessageSerializer;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.output.Response;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class InterviewerOrchestratorService {

    private final ChatLanguageModel chatModel;
    private final InterviewIntentService interviewIntentService;
    private final InterviewFlowPolicyService interviewFlowPolicyService;
    private final InterviewPlanService interviewPlanService;
    private final InterviewScoringAgentService interviewScoringAgentService;
    private final InterviewRetrievalAgentService interviewRetrievalAgentService;
    private final AgentRunTraceService traceService;
    private final ContextBudgetService contextBudgetService;
    private final AgentRunContextStore runContextStore;
    private final AgentStateGraph stateGraph = AgentStateGraph.interviewerOrchestrator();
    private final Map<String, RunContext> pendingRuns = new ConcurrentHashMap<>();
    private final ObjectMapper objectMapper = new ObjectMapper();

    public InterviewerOrchestratorService(@Qualifier("interviewChatModel") ChatLanguageModel chatModel,
                                          InterviewIntentService interviewIntentService,
                                          InterviewFlowPolicyService interviewFlowPolicyService,
                                          InterviewPlanService interviewPlanService,
                                          InterviewScoringAgentService interviewScoringAgentService,
                                          InterviewRetrievalAgentService interviewRetrievalAgentService,
                                          AgentRunTraceService traceService,
                                          ContextBudgetService contextBudgetService,
                                          AgentRunContextStore runContextStore) {
        this.chatModel = chatModel;
        this.interviewIntentService = interviewIntentService;
        this.interviewFlowPolicyService = interviewFlowPolicyService;
        this.interviewPlanService = interviewPlanService;
        this.interviewScoringAgentService = interviewScoringAgentService;
        this.interviewRetrievalAgentService = interviewRetrievalAgentService;
        this.traceService = traceService;
        this.contextBudgetService = contextBudgetService;
        this.runContextStore = runContextStore;
    }

    public OrchestratorResult generateReply(String systemContext,
                                            InterviewPlan plan,
                                            InterviewState state,
                                            String userMessage,
                                            String resume,
                                            String company,
                                            String department,
                                            List<ChatMessage> memoryMessages) {
        return generateReply(systemContext, plan, state, userMessage, resume, company, department, memoryMessages, AgentRuntimeOptions.none());
    }

    public OrchestratorResult generateReply(String systemContext,
                                            InterviewPlan plan,
                                            InterviewState state,
                                            String userMessage,
                                            String resume,
                                            String company,
                                            String department,
                                            List<ChatMessage> memoryMessages,
                                            AgentRuntimeOptions options) {
        String traceId = UUID.randomUUID().toString();
        AgentRunState runState = AgentRunState.start(traceId, "chat-session", state != null ? state.getSessionId() : null, "interviewer_orchestrator");
        RunContext context = new RunContext(
                traceId,
                System.currentTimeMillis(),
                systemContext,
                plan,
                state,
                userMessage,
                resume,
                company,
                department,
                memoryMessages != null ? List.copyOf(memoryMessages) : List.of(),
                runState
        );
        return executeGraph(context, stateGraph.getEntryStep(), options != null ? options : AgentRuntimeOptions.none());
    }

    public OrchestratorResult resume(String traceId, boolean approved) {
        return resume(traceId, approved, (input, result) -> {});
    }

    synchronized OrchestratorResult resume(String traceId, boolean approved,
            java.util.function.BiConsumer<ResumeInput, OrchestratorResult> beforeCompletion) {
        RunContext context = restoreRunContext(traceId);
        if (context == null) {
            context = pendingRuns.get(traceId);
        }
        if (context == null) {
            throw new IllegalArgumentException("未找到可恢复的 agent run: " + traceId);
        }
        pendingRuns.put(traceId, context);
        if (context.runState.getStatus() == AgentRunState.Status.WAITING_APPROVAL && !approved) {
            return new OrchestratorResult(null, currentState(context), context.runState);
        }
        String approvalId = context.runState.getPendingApprovalId();
        AgentStep resumeStep = context.runState.getResumeStep();
        markLatestApprovalCheckpoint(context, approved);
        context.runState.resume();
        context.runState.addStepResult(StepResult.succeeded(
                resumeStep,
                approved ? "人工审批通过，恢复运行" : "从暂停点恢复运行",
                mapOf("approvalId", approvalId, "resumeStep", resumeStep != null ? resumeStep.name() : null)
        ));
        persistPendingRun(
                context,
                resumeStep,
                approved ? ApprovalStatus.APPROVED : ApprovalStatus.NOT_REQUIRED,
                approvalId
        );
        ResumeInput resumeInput = new ResumeInput(context.userMessage, context.resume,
                context.company, context.department, context.plan);
        return executeGraph(context, resumeStep, AgentRuntimeOptions.none(), result ->
                beforeCompletion.accept(resumeInput, result));
    }

    /** 删除会话时清理该会话尚未完成的运行快照，避免恢复出已删除的面试。 */
    public void deletePendingRunsBySession(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return;
        pendingRuns.entrySet().removeIf(entry -> sessionId.equals(currentSessionId(entry.getValue())));
        runContextStore.deleteBySessionId(sessionId);
    }

    public AgentRunState pendingRunState(String traceId) {
        RunContext context = restoreRunContext(traceId);
        if (context == null) {
            context = pendingRuns.get(traceId);
        }
        return context != null ? context.runState : null;
    }

    public AgentStateGraph stateGraph() {
        return stateGraph;
    }

    private OrchestratorResult executeGraph(RunContext context, AgentStep startStep, AgentRuntimeOptions options) {
        return executeGraph(context, startStep, options, result -> {});
    }

    private OrchestratorResult executeGraph(RunContext context, AgentStep startStep, AgentRuntimeOptions options,
                                            java.util.function.Consumer<OrchestratorResult> beforeCompletion) {
        AgentStep step = startStep;
        while (step != null) {
            OrchestratorResult suspended = maybeSuspend(context, step, options);
            if (suspended != null) {
                return suspended;
            }
            executeStep(context, step);
            if (step == AgentStep.COMPLETE_RUN) {
                int answeredOrder = context.baseState != null
                        ? context.baseState.getCurrentQuestionOrder()
                        : currentState(context).getCurrentQuestionOrder();
                OrchestratorResult result = new OrchestratorResult(context.reply, currentState(context),
                        context.runState, context.assessment, answeredOrder);
                beforeCompletion.accept(result);
                if (pendingRuns.remove(context.traceId) != null) {
                    runContextStore.delete(context.traceId);
                }
                return result;
            }
            step = stateGraph.nextStep(step, isSessionEnded(context));
        }
        context.runState.fail("状态图缺少下一步转移");
        traceService.record(context.traceId, "chat-session", currentSessionId(context), "interviewer_orchestrator",
                "state_graph", context.userMessage, traceRequest(context.runState, context.intent, currentState(context),
                        context.retrievalResult, context.assessment, context.budget),
                null, "error", context.runState.getErrorMessage(), System.currentTimeMillis() - context.startedAt);
        throw new IllegalStateException("状态图缺少下一步转移");
    }

    private OrchestratorResult maybeSuspend(RunContext context, AgentStep step, AgentRuntimeOptions options) {
        if (options.requiresApprovalBefore(step)) {
            String approvalId = UUID.randomUUID().toString();
            Map<String, Object> data = mapOf(
                    "approvalId", approvalId,
                    "resumeStep", step.name(),
                    "reason", options.getApprovalReason() != null ? options.getApprovalReason() : "approval_required_before_" + step.name()
            );
            Checkpoint checkpoint = Checkpoint.of(step, step, "approval_required", currentState(context), data, true);
            context.runState.addCheckpoint(checkpoint);
            context.runState.addStepResult(StepResult.waitingApproval(step, "等待人工审批", data));
            context.runState.waitForApproval(step, approvalId, "approval_required");
            pendingRuns.put(context.traceId, context);
            persistPendingRun(context, step, ApprovalStatus.PENDING, approvalId);
            traceService.record(context.traceId, "chat-session", currentSessionId(context), "interviewer_orchestrator",
                    "waiting_approval", context.userMessage,
                    traceRequest(context.runState, context.intent, currentState(context), context.retrievalResult, context.assessment, context.budget),
                    safeJson("checkpointId", checkpoint.getId()), "waiting_approval", null, System.currentTimeMillis() - context.startedAt);
            return new OrchestratorResult(null, currentState(context), context.runState);
        }
        if (options.shouldPauseBefore(step)) {
            Map<String, Object> data = mapOf(
                    "resumeStep", step.name(),
                    "reason", "manual_pause_before_" + step.name()
            );
            Checkpoint checkpoint = Checkpoint.of(step, step, "manual_pause", currentState(context), data, false);
            context.runState.addCheckpoint(checkpoint);
            context.runState.addStepResult(StepResult.paused(step, "运行已暂停", data));
            context.runState.pause(step, "manual_pause");
            pendingRuns.put(context.traceId, context);
            persistPendingRun(context, step, ApprovalStatus.NOT_REQUIRED, null);
            traceService.record(context.traceId, "chat-session", currentSessionId(context), "interviewer_orchestrator",
                    "paused", context.userMessage,
                    traceRequest(context.runState, context.intent, currentState(context), context.retrievalResult, context.assessment, context.budget),
                    safeJson("checkpointId", checkpoint.getId()), "paused", null, System.currentTimeMillis() - context.startedAt);
            return new OrchestratorResult(null, currentState(context), context.runState);
        }
        return null;
    }

    private void executeStep(RunContext context, AgentStep step) {
        switch (step) {
            case INITIALIZE_RUN -> initializeRun(context);
            case DETECT_INTENT -> detectIntent(context);
            case ASSESS_ANSWER -> assessAnswer(context);
            case APPLY_TURN_DECISION -> applyTurnDecision(context);
            case RETRIEVE_CONTEXT -> retrieveContext(context);
            case BUILD_PROMPT -> buildPrompt(context);
            case APPLY_CONTEXT_BUDGET -> applyContextBudget(context);
            case GENERATE_REPLY -> generateModelReply(context);
            case COMPLETE_RUN -> completeRun(context);
        }
    }

    private void initializeRun(RunContext context) {
        context.baseState = context.initialState != null
                ? context.initialState
                : interviewFlowPolicyService.initializeState("", context.plan);
        context.runState.setSessionId(context.baseState.getSessionId());
        context.runState.addStepResult(StepResult.succeeded(
                AgentStep.INITIALIZE_RUN,
                "初始化 Orchestrator 运行态",
                mapOf(
                        "hasPlan", context.plan != null,
                        "currentQuestionOrder", context.baseState.getCurrentQuestionOrder(),
                        "memoryMessageCount", context.memoryMessages.size(),
                        "stateGraphEdges", stateGraph.getTransitions().size()
                )
        ));
    }

    private void detectIntent(RunContext context) {
        context.intent = interviewIntentService.detectIntent(context.userMessage);
        int requested = interviewPlanService.explicitQuestionOrder(context.plan, context.userMessage);
        if (context.intent == UserIntent.ANSWER && requested > 0
                && requested != context.baseState.getCurrentQuestionOrder()) {
            context.baseState.setCurrentQuestionOrder(requested);
            context.baseState.setCurrentFollowupRound(0);
        }
        context.runState.addStepResult(StepResult.succeeded(
                AgentStep.DETECT_INTENT,
                "识别用户意图",
                mapOf("intent", context.intent.name())
        ));
    }

    private void assessAnswer(RunContext context) {
        String currentQuestion = summarizeCurrentQuestion(context.plan, context.baseState.getCurrentQuestionOrder());
        if (context.intent == UserIntent.ANSWER && !currentQuestion.isBlank()) {
            context.assessment = interviewScoringAgentService.buildTurnAssessment(
                    currentQuestion,
                    context.userMessage,
                    context.resume,
                    context.company,
                    context.department
            );
            context.runState.addStepResult(StepResult.succeeded(
                    AgentStep.ASSESS_ANSWER,
                    "完成当前回答评分",
                    mapOf(
                            "currentQuestionOrder", context.baseState.getCurrentQuestionOrder(),
                            "overallSignal", context.assessment.getOverallSignal(),
                            "canAdvance", context.assessment.isCanAdvance(),
                            "recommendedFollowupCount", context.assessment.getRecommendedFollowupFocus().size()
                    )
            ));
        } else {
            context.runState.addStepResult(StepResult.skipped(
                    AgentStep.ASSESS_ANSWER,
                    "当前轮无需评分",
                    mapOf("reason", context.intent != UserIntent.ANSWER ? "intent=" + context.intent.name() : "empty_current_question")
            ));
        }
    }

    private void applyTurnDecision(RunContext context) {
        context.nextState = interviewFlowPolicyService.applyTurnDecision(
                context.baseState,
                context.plan,
                context.intent,
                context.userMessage,
                context.assessment
        );
        context.runState.addStepResult(StepResult.succeeded(
                AgentStep.APPLY_TURN_DECISION,
                "应用面试状态转移",
                stateSummary(context.nextState, context.intent, context.assessment)
        ));
        context.runState.addCheckpoint(Checkpoint.of(
                AgentStep.APPLY_TURN_DECISION,
                AgentStep.RETRIEVE_CONTEXT,
                "state_after_turn_decision",
                context.nextState,
                stateSummary(context.nextState, context.intent, context.assessment),
                false
        ));
    }

    private void retrieveContext(RunContext context) {
        context.retrievalResult = interviewRetrievalAgentService.retrieveForTurn(
                context.plan,
                context.nextState.getCurrentQuestionOrder(),
                context.userMessage,
                context.company,
                context.department
        );
        context.runState.addStepResult(StepResult.succeeded(
                AgentStep.RETRIEVE_CONTEXT,
                "完成 RAG 上下文检索",
                retrievalSummary(context.retrievalResult)
        ));
        context.runState.addCheckpoint(Checkpoint.of(
                AgentStep.RETRIEVE_CONTEXT,
                isSessionEnded(context) ? AgentStep.COMPLETE_RUN : AgentStep.BUILD_PROMPT,
                "retrieval_ready",
                null,
                retrievalSummary(context.retrievalResult),
                false
        ));
    }

    private void buildPrompt(RunContext context) {
        StringBuilder system = new StringBuilder(context.systemContext);
        system.append("\n\n【主面试官编排要求】\n");
        system.append("你是唯一对外发言的主面试官。检索、评分、教练都只是后台辅助，不要在正常面试模式下暴露“评分系统”或“教练系统”的存在。");
        system.append("\n请严格根据当前模式回复。");

        if (context.plan != null) {
            system.append("\n\n【结构化面试计划】\n").append(interviewPlanService.buildPlanPrompt(context.plan, context.nextState.getCurrentQuestionOrder()));
        }
        if (context.assessment != null) {
            system.append("\n\n【后台评分草稿，仅供主面试官内部参考，不要直接照搬输出】\n");
            system.append("整体信号：").append(context.assessment.getOverallSignal()).append('\n');
            if (!context.assessment.getMissingPoints().isEmpty()) {
                system.append("候选人当前缺失点：").append(String.join("；", context.assessment.getMissingPoints())).append('\n');
            }
            if (!context.assessment.getRecommendedFollowupFocus().isEmpty()) {
                system.append("建议优先追问：").append(String.join("；", context.assessment.getRecommendedFollowupFocus())).append('\n');
            }
            system.append("是否可切题：").append(context.assessment.isCanAdvance() ? "可以考虑切题" : "应继续深挖").append('\n');
        }
        if (context.nextState.getMode() == Mode.COACHING) {
            system.append("\n\n【当前模式】\n候选人刚刚主动请求提示或参考答案。请短答讲解，控制在 220 字内，讲完后提醒“如果继续模拟面试，请直接继续作答当前题或切到下一题”。");
        } else {
            system.append("\n\n【当前模式】\n正常面试模式。请继续作为同一位面试官围绕当前题深挖，先简短点评，再只追问 1 个最关键的问题。");
        }
        system.append(interviewRetrievalAgentService.formatForPrompt(context.retrievalResult));
        system.append("\n\n【当前面试状态】\n").append(toJson(context.nextState));
        context.prompt = system.toString();
        context.runState.addStepResult(StepResult.succeeded(
                AgentStep.BUILD_PROMPT,
                "完成主面试官提示词构建",
                mapOf(
                        "mode", context.nextState.getMode().name(),
                        "systemChars", system.length(),
                        "hasAssessment", context.assessment != null,
                        "retrievalHitCount", context.retrievalResult != null ? context.retrievalResult.getSnippets().size() : 0
                )
        ));
    }

    private void applyContextBudget(RunContext context) {
        context.budget = contextBudgetService.build(context.prompt, context.memoryMessages);
        context.messages = context.budget.getMessages();
        context.runState.addStepResult(StepResult.succeeded(
                AgentStep.APPLY_CONTEXT_BUDGET,
                "应用上下文预算",
                mapOf(
                        "contextBudgetChars", context.budget.getBudgetChars(),
                        "contextSystemChars", context.budget.getSystemChars(),
                        "contextMemoryChars", context.budget.getMemoryChars(),
                        "keptMemoryMessages", context.budget.getKeptMemoryMessages(),
                        "droppedMemoryMessages", context.budget.getDroppedMemoryMessages()
                )
        ));
        context.runState.addCheckpoint(Checkpoint.of(
                AgentStep.APPLY_CONTEXT_BUDGET,
                AgentStep.GENERATE_REPLY,
                "prompt_ready_for_generation",
                null,
                mapOf(
                        "messageCount", context.messages.size(),
                        "contextBudgetChars", context.budget.getBudgetChars(),
                        "retrievalHitCount", context.retrievalResult != null ? context.retrievalResult.getSnippets().size() : 0
                ),
                false
        ));
    }

    private void generateModelReply(RunContext context) {
        try {
            Response<AiMessage> response = chatModel.generate(context.messages);
            context.reply = response.content().text();
            context.runState.addStepResult(StepResult.succeeded(
                    AgentStep.GENERATE_REPLY,
                    "主面试官回复生成成功",
                    mapOf("replyLength", context.reply != null ? context.reply.length() : 0)
            ));
        } catch (Exception e) {
            context.runState.addStepResult(StepResult.failed(
                    AgentStep.GENERATE_REPLY,
                    "主面试官回复生成失败",
                    e.getMessage(),
                    stateSummary(context.nextState, context.intent, context.assessment)
            ));
            context.runState.fail(e.getMessage());
            traceService.record(context.traceId, "chat-session", currentSessionId(context), "interviewer_orchestrator",
                    "generate_reply", context.userMessage, traceRequest(context.runState, context.intent, context.nextState,
                            context.retrievalResult, context.assessment, context.budget),
                    null, "error", e.getMessage(), System.currentTimeMillis() - context.startedAt);
            throw e;
        }
    }

    private void completeRun(RunContext context) {
        if (isSessionEnded(context) && context.reply == null) {
            context.reply = "本场模拟已结束，正在为你生成整场评价。";
            context.runState.addStepResult(StepResult.skipped(
                    AgentStep.BUILD_PROMPT,
                    "会话已结束，跳过模型提示词构建",
                    mapOf("mode", context.nextState.getMode().name())
            ));
            context.runState.addStepResult(StepResult.succeeded(
                    AgentStep.COMPLETE_RUN,
                    "结束态回复已生成",
                    mapOf("replyLength", context.reply.length())
            ));
            context.runState.complete();
            traceService.record(context.traceId, "chat-session", currentSessionId(context), "interviewer_orchestrator",
                    "ended", context.userMessage, traceRequest(context.runState, context.intent, context.nextState,
                            context.retrievalResult, context.assessment, null),
                    safeJson("reply", context.reply), "ok", null, System.currentTimeMillis() - context.startedAt);
            return;
        }
        context.runState.addStepResult(StepResult.succeeded(
                AgentStep.COMPLETE_RUN,
                "Orchestrator 运行完成",
                stateSummary(context.nextState, context.intent, context.assessment)
        ));
        context.runState.complete();
        traceService.record(context.traceId, "chat-session", currentSessionId(context), "interviewer_orchestrator",
                "generate_reply", context.userMessage, traceRequest(context.runState, context.intent, context.nextState,
                        context.retrievalResult, context.assessment, context.budget),
                safeJson("reply", context.reply), "ok", null, System.currentTimeMillis() - context.startedAt);
    }

    private boolean isSessionEnded(RunContext context) {
        return context.nextState != null && context.nextState.getMode() == Mode.ENDED;
    }

    private InterviewState currentState(RunContext context) {
        return context.nextState != null ? context.nextState : context.baseState;
    }

    private String currentSessionId(RunContext context) {
        InterviewState state = currentState(context);
        return state != null ? state.getSessionId() : null;
    }

    private void markLatestApprovalCheckpoint(RunContext context, boolean approved) {
        if (!approved) {
            return;
        }
        for (int i = context.runState.getCheckpoints().size() - 1; i >= 0; i--) {
            Checkpoint checkpoint = context.runState.getCheckpoints().get(i);
            if (checkpoint.isRequiresApproval()) {
                checkpoint.setApproved(true);
                return;
            }
        }
    }

    private String toJson(InterviewState state) {
        try {
            return objectMapper.writeValueAsString(state);
        } catch (JsonProcessingException e) {
            return "{\"mode\":\"INTERVIEW\"}";
        }
    }

    public String summarizeCurrentQuestion(InterviewPlan plan, int order) {
        if (plan == null) {
            return "";
        }
        for (QuestionPlanItem item : plan.getItems()) {
            if (item.getOrder() == order) {
                return item.getQuestion();
            }
        }
        return "";
    }

    private Map<String, Object> stateSummary(InterviewState state,
                                             UserIntent intent,
                                             InterviewTurnAssessment assessment) {
        return mapOf(
                "intent", intent != null ? intent.name() : null,
                "mode", state != null && state.getMode() != null ? state.getMode().name() : null,
                "currentQuestionOrder", state != null ? state.getCurrentQuestionOrder() : null,
                "currentFollowupRound", state != null ? state.getCurrentFollowupRound() : null,
                "assessmentSignal", assessment != null ? assessment.getOverallSignal() : null,
                "canAdvance", assessment != null ? assessment.isCanAdvance() : null
        );
    }

    private Map<String, Object> retrievalSummary(InterviewRetrievalResult retrievalResult) {
        List<String> snippets = retrievalResult != null && retrievalResult.getSnippets() != null
                ? retrievalResult.getSnippets()
                : List.of();
        return mapOf(
                "retrievalHitCount", snippets.size(),
                "focusedCategory", retrievalResult != null ? retrievalResult.getFocusedCategory() : null,
                "retrievalReason", retrievalResult != null ? retrievalResult.getRetrievalReason() : null,
                "retrievalSnippets", snippets.stream().limit(3).map(this::truncateTraceSnippet).toList()
        );
    }

    private Map<String, Object> mapOf(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            map.put(String.valueOf(pairs[i]), pairs[i + 1]);
        }
        return map;
    }

    private String traceRequest(AgentRunState runState,
                                UserIntent intent,
                                InterviewState state,
                                InterviewRetrievalResult retrievalResult,
                                InterviewTurnAssessment assessment,
                                ContextBudgetResult budget) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("intent", intent != null ? intent.name() : null);
        map.put("mode", state != null && state.getMode() != null ? state.getMode().name() : null);
        map.put("currentQuestionOrder", state != null ? state.getCurrentQuestionOrder() : null);
        map.put("currentFollowupRound", state != null ? state.getCurrentFollowupRound() : null);
        map.put("retrievalHitCount", retrievalResult != null && retrievalResult.getSnippets() != null ? retrievalResult.getSnippets().size() : 0);
        map.put("focusedCategory", retrievalResult != null ? retrievalResult.getFocusedCategory() : null);
        if (retrievalResult != null && retrievalResult.getSnippets() != null && !retrievalResult.getSnippets().isEmpty()) {
            map.put("retrievalSnippets", retrievalResult.getSnippets().stream()
                    .limit(3)
                    .map(this::truncateTraceSnippet)
                    .toList());
        }
        map.put("assessmentSignal", assessment != null ? assessment.getOverallSignal() : null);
        map.put("canAdvance", assessment != null ? assessment.isCanAdvance() : null);
        map.put("agentRunState", runState);
        if (budget != null) {
            map.put("contextBudgetChars", budget.getBudgetChars());
            map.put("contextSystemChars", budget.getSystemChars());
            map.put("contextMemoryChars", budget.getMemoryChars());
            map.put("keptMemoryMessages", budget.getKeptMemoryMessages());
            map.put("droppedMemoryMessages", budget.getDroppedMemoryMessages());
        }
        return toJson(map);
    }

    private String truncateTraceSnippet(String snippet) {
        if (snippet == null || snippet.length() <= 180) {
            return snippet;
        }
        return snippet.substring(0, 180) + "...";
    }

    private String safeJson(String key, String value) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put(key, value != null ? value : "");
        return toJson(map);
    }

    private String toJson(Map<String, Object> map) {
        try {
            return objectMapper.writeValueAsString(map);
        } catch (JsonProcessingException e) {
            return "{}";
        }
    }

    private void persistPendingRun(RunContext context,
                                   AgentStep graphNode,
                                   ApprovalStatus approvalStatus,
                                   String approvalId) {
        Checkpoint checkpoint = latestCheckpoint(context.runState);
        if (graphNode == null || checkpoint == null) {
            throw new IllegalStateException("无法持久化缺少 graph node 或 checkpoint 的 agent run: " + context.traceId);
        }

        PersistedRunInput input = new PersistedRunInput(
                context.startedAt,
                context.systemContext,
                context.plan,
                context.initialState,
                context.userMessage,
                context.resume,
                context.company,
                context.department,
                ChatMessageSerializer.messagesToJson(context.memoryMessages),
                context.baseState,
                context.nextState,
                context.intent,
                context.assessment,
                context.retrievalResult,
                context.prompt,
                ChatMessageSerializer.messagesToJson(context.messages),
                context.reply
        );

        AgentRunContextEntity entity = new AgentRunContextEntity();
        entity.setTraceId(context.traceId);
        entity.setSessionId(currentSessionId(context));
        entity.setGraphNode(graphNode.name());
        entity.setCheckpointJson(writeJson(checkpoint));
        entity.setRunStateJson(writeJson(context.runState));
        entity.setInputJson(writeJson(input));
        entity.setApprovalStatus(approvalStatus);
        entity.setApprovalId(approvalId);
        runContextStore.save(entity);
    }

    private RunContext restoreRunContext(String traceId) {
        return runContextStore.find(traceId)
                .map(this::restoreRunContext)
                .orElse(null);
    }

    private RunContext restoreRunContext(AgentRunContextEntity entity) {
        try {
            PersistedRunInput input = readJson(entity.getInputJson(), PersistedRunInput.class);
            AgentRunState runState = readJson(entity.getRunStateJson(), AgentRunState.class);
            Checkpoint checkpoint = readJson(entity.getCheckpointJson(), Checkpoint.class);
            AgentStep graphNode = AgentStep.valueOf(entity.getGraphNode());
            restoreLatestCheckpoint(runState, checkpoint);
            restoreApprovalState(entity, runState, checkpoint);
            runState.setResumeStep(graphNode);

            RunContext context = new RunContext(
                    entity.getTraceId(),
                    input.startedAt(),
                    input.systemContext(),
                    input.plan(),
                    input.initialState(),
                    input.userMessage(),
                    input.resume(),
                    input.company(),
                    input.department(),
                    ChatMessageDeserializer.messagesFromJson(input.memoryMessagesJson()),
                    runState
            );
            context.baseState = input.baseState();
            context.nextState = input.nextState();
            context.intent = input.intent();
            context.assessment = input.assessment();
            context.retrievalResult = input.retrievalResult();
            context.prompt = input.prompt();
            context.messages = ChatMessageDeserializer.messagesFromJson(input.messagesJson());
            context.reply = input.reply();
            return context;
        } catch (RuntimeException e) {
            throw new IllegalStateException("恢复 agent run context 失败: " + entity.getTraceId(), e);
        }
    }

    private Checkpoint latestCheckpoint(AgentRunState runState) {
        List<Checkpoint> checkpoints = runState.getCheckpoints();
        return checkpoints.isEmpty() ? null : checkpoints.get(checkpoints.size() - 1);
    }

    private void restoreLatestCheckpoint(AgentRunState runState, Checkpoint checkpoint) {
        List<Checkpoint> checkpoints = runState.getCheckpoints();
        if (checkpoints.isEmpty()) {
            checkpoints.add(checkpoint);
        } else {
            checkpoints.set(checkpoints.size() - 1, checkpoint);
        }
    }

    private void restoreApprovalState(AgentRunContextEntity entity,
                                      AgentRunState runState,
                                      Checkpoint checkpoint) {
        if (entity.getApprovalStatus() == ApprovalStatus.PENDING) {
            runState.setStatus(AgentRunState.Status.WAITING_APPROVAL);
            runState.setPendingApprovalId(entity.getApprovalId());
        } else if (entity.getApprovalStatus() == ApprovalStatus.APPROVED) {
            checkpoint.setApproved(true);
            runState.setStatus(AgentRunState.Status.RUNNING);
            runState.setPendingApprovalId(null);
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("序列化 agent run context 失败", e);
        }
    }

    private <T> T readJson(String json, Class<T> type) {
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("反序列化 agent run context 失败", e);
        }
    }

    private record PersistedRunInput(long startedAt,
                                     String systemContext,
                                     InterviewPlan plan,
                                     InterviewState initialState,
                                     String userMessage,
                                     String resume,
                                     String company,
                                     String department,
                                     String memoryMessagesJson,
                                     InterviewState baseState,
                                     InterviewState nextState,
                                     UserIntent intent,
                                     InterviewTurnAssessment assessment,
                                     InterviewRetrievalResult retrievalResult,
                                     String prompt,
                                     String messagesJson,
                                     String reply) {
    }

    private static class RunContext {
        final String traceId;
        final long startedAt;
        final String systemContext;
        final InterviewPlan plan;
        final InterviewState initialState;
        final String userMessage;
        final String resume;
        final String company;
        final String department;
        final List<ChatMessage> memoryMessages;
        final AgentRunState runState;

        InterviewState baseState;
        InterviewState nextState;
        UserIntent intent;
        InterviewTurnAssessment assessment;
        InterviewRetrievalResult retrievalResult;
        String prompt;
        ContextBudgetResult budget;
        List<ChatMessage> messages = List.of();
        String reply;

        RunContext(String traceId,
                   long startedAt,
                   String systemContext,
                   InterviewPlan plan,
                   InterviewState initialState,
                   String userMessage,
                   String resume,
                   String company,
                   String department,
                   List<ChatMessage> memoryMessages,
                   AgentRunState runState) {
            this.traceId = traceId;
            this.startedAt = startedAt;
            this.systemContext = systemContext != null ? systemContext : "";
            this.plan = plan;
            this.initialState = initialState;
            this.userMessage = userMessage;
            this.resume = resume;
            this.company = company;
            this.department = department;
            this.memoryMessages = memoryMessages != null ? memoryMessages : List.of();
            this.runState = runState;
        }
    }

    record ResumeInput(String userMessage, String resume, String company, String department, InterviewPlan plan) {}

    public static final class OrchestratorResult {
        private final String reply;
        private final InterviewState state;
        private final AgentRunState runState;
        private final InterviewTurnAssessment assessment;
        private final int answeredQuestionOrder;

        public OrchestratorResult(String reply, InterviewState state, AgentRunState runState) {
            this(reply, state, runState, null, 0);
        }

        public OrchestratorResult(String reply, InterviewState state, AgentRunState runState,
                                  InterviewTurnAssessment assessment, int answeredQuestionOrder) {
            this.reply = reply;
            this.state = state;
            this.runState = runState;
            this.assessment = assessment;
            this.answeredQuestionOrder = answeredQuestionOrder;
        }

        public String reply() { return reply; }
        public InterviewState state() { return state; }
        public AgentRunState runState() { return runState; }
        public InterviewTurnAssessment assessment() { return assessment; }
        public int answeredQuestionOrder() { return answeredQuestionOrder; }
    }
}
