package com.interview.assistant.service;

import com.interview.assistant.capability.ResumeGroundingCapability;
import com.interview.assistant.entity.AgentRunContextEntity;
import com.interview.assistant.model.AgentRuntimeOptions;
import com.interview.assistant.model.AgentRunState;
import com.interview.assistant.model.AgentStep;
import com.interview.assistant.model.InterviewPlan;
import com.interview.assistant.model.InterviewState;
import com.interview.assistant.model.InterviewTurnAssessment;
import com.interview.assistant.model.InterviewRetrievalResult;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.output.Response;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InterviewerOrchestratorServiceTest {

    @Test
    void shouldPauseAndResumeBeforeGeneration() {
        FakeChatModel chatModel = new FakeChatModel("继续追问一下缓存一致性。");
        InMemoryRunContextStore runContextStore = new InMemoryRunContextStore();
        InterviewerOrchestratorService service = service(chatModel, runContextStore);

        AgentRuntimeOptions options = AgentRuntimeOptions.none();
        options.setPauseBeforeStep(AgentStep.GENERATE_REPLY);

        var paused = service.generateReply(
                "system",
                null,
                null,
                "我会用本地缓存加 Redis。",
                "",
                "字节",
                "后端",
                List.of(UserMessage.from("我会用本地缓存加 Redis。")),
                options
        );

        assertEquals("", paused.state().getSessionId());
        assertEquals(AgentRunState.Status.PAUSED, paused.runState().getStatus());
        assertEquals(AgentStep.GENERATE_REPLY, paused.runState().getResumeStep());
        assertEquals(AgentStep.GENERATE_REPLY, paused.runState().getCheckpoints()
                .get(paused.runState().getCheckpoints().size() - 1)
                .getResumeStep());
        assertEquals(0, chatModel.calls);
        AgentRunContextEntity persisted = runContextStore.find(paused.runState().getTraceId()).orElseThrow();
        assertEquals(AgentStep.GENERATE_REPLY.name(), persisted.getGraphNode());
        assertEquals(AgentRunContextEntity.ApprovalStatus.NOT_REQUIRED, persisted.getApprovalStatus());
        assertFalse(persisted.getCheckpointJson().isBlank());
        assertFalse(persisted.getInputJson().isBlank());

        var resumed = service(chatModel, runContextStore).resume(paused.runState().getTraceId(), false);

        assertEquals("继续追问一下缓存一致性。", resumed.reply());
        assertEquals(AgentRunState.Status.COMPLETED, resumed.runState().getStatus());
        assertEquals(1, chatModel.calls);
        assertFalse(runContextStore.find(paused.runState().getTraceId()).isPresent());
    }

    @Test
    void shouldWaitForApprovalBeforeGeneration() {
        FakeChatModel chatModel = new FakeChatModel("审批后继续追问。");
        InMemoryRunContextStore runContextStore = new InMemoryRunContextStore();
        InterviewerOrchestratorService service = service(chatModel, runContextStore);

        AgentRuntimeOptions options = AgentRuntimeOptions.none();
        options.setApprovalRequiredBeforeStep(AgentStep.GENERATE_REPLY);
        options.setApprovalReason("generation needs human approval");

        var waiting = service.generateReply(
                "system",
                null,
                null,
                "我会用消息队列削峰。",
                "",
                "美团",
                "后端",
                List.of(UserMessage.from("我会用消息队列削峰。")),
                options
        );

        assertEquals(AgentRunState.Status.WAITING_APPROVAL, waiting.runState().getStatus());
        assertNotNull(waiting.runState().getPendingApprovalId());
        assertEquals(0, chatModel.calls);
        AgentRunContextEntity persisted = runContextStore.find(waiting.runState().getTraceId()).orElseThrow();
        assertEquals(AgentRunContextEntity.ApprovalStatus.PENDING, persisted.getApprovalStatus());
        assertEquals(waiting.runState().getPendingApprovalId(), persisted.getApprovalId());

        InterviewerOrchestratorService restartedService = service(chatModel, runContextStore);
        var stillWaiting = restartedService.resume(waiting.runState().getTraceId(), false);
        assertEquals(AgentRunState.Status.WAITING_APPROVAL, stillWaiting.runState().getStatus());
        assertEquals(0, chatModel.calls);

        var approved = restartedService.resume(waiting.runState().getTraceId(), true);
        assertEquals("审批后继续追问。", approved.reply());
        assertEquals(AgentRunState.Status.COMPLETED, approved.runState().getStatus());
        assertEquals(true, approved.runState().getCheckpoints()
                .get(approved.runState().getCheckpoints().size() - 1)
                .isApproved());
        assertEquals(1, chatModel.calls);
    }

    @Test
    void explicitQuestionNumberShouldScoreTheSelectedQuestion() {
        FakeChatModel chatModel = new FakeChatModel("继续追问缓存。");
        CapturingScoringService scoringService = new CapturingScoringService();
        InterviewerOrchestratorService service = service(chatModel, new InMemoryRunContextStore(), scoringService);
        InterviewPlanService planService = new InterviewPlanService(new ResumeGroundingCapability());
        InterviewPlan plan = planService.buildPlan("字节跳动", "后端", "",
                "1. 第一题数据库\n2. 第二题缓存\n3. 第三题消息");
        InterviewState state = new InterviewFlowPolicyService().initializeState("sess-q3", plan);

        service.generateReply("system", plan, state, "第3题，我解决了消息重试问题",
                "", "字节跳动", "后端", List.of(UserMessage.from("第3题，我解决了消息重试问题")));

        assertTrue(scoringService.question.contains("第三题消息"), scoringService.question);
    }

    @Test
    void deletingSessionShouldRemovePendingCheckpoint() {
        FakeChatModel chatModel = new FakeChatModel("继续追问。");
        InMemoryRunContextStore store = new InMemoryRunContextStore();
        InterviewerOrchestratorService service = service(chatModel, store, new CapturingScoringService());
        InterviewPlanService planService = new InterviewPlanService(new ResumeGroundingCapability());
        InterviewPlan plan = planService.buildPlan("字节跳动", "后端", "", "1. 第一题");
        InterviewState state = new InterviewFlowPolicyService().initializeState("sess-clean", plan);
        AgentRuntimeOptions options = AgentRuntimeOptions.none();
        options.setPauseBeforeStep(AgentStep.GENERATE_REPLY);

        var paused = service.generateReply("system", plan, state, "我的回答", "", "字节跳动", "后端",
                List.of(UserMessage.from("我的回答")), options);
        assertEquals("sess-clean", store.find(paused.runState().getTraceId()).orElseThrow().getSessionId());

        service.deletePendingRunsBySession("sess-clean");

        assertFalse(store.find(paused.runState().getTraceId()).isPresent());
    }

    private InterviewerOrchestratorService service(ChatLanguageModel chatModel,
                                                    AgentRunContextStore runContextStore) {
        return service(chatModel, runContextStore, new InterviewScoringAgentService(null, null, null));
    }

    private InterviewerOrchestratorService service(ChatLanguageModel chatModel,
                                                    AgentRunContextStore runContextStore,
                                                    InterviewScoringAgentService scoringService) {
        return new InterviewerOrchestratorService(
                chatModel,
                new InterviewIntentService(),
                new InterviewFlowPolicyService(),
                new InterviewPlanService(new ResumeGroundingCapability()),
                scoringService,
                new FakeRetrievalService(),
                new NoopTraceService(),
                new ContextBudgetService(12000, 1200),
                runContextStore
        );
    }

    private static class CapturingScoringService extends InterviewScoringAgentService {
        private String question;

        CapturingScoringService() {
            super(null, null, null);
        }

        @Override
        public InterviewTurnAssessment buildTurnAssessment(String question, String answer,
                                                           String resume, String company, String department) {
            this.question = question;
            return new InterviewTurnAssessment();
        }
    }

    private static class InMemoryRunContextStore extends AgentRunContextStore {
        private final Map<String, AgentRunContextEntity> contexts = new ConcurrentHashMap<>();

        InMemoryRunContextStore() {
            super(null);
        }

        @Override
        public AgentRunContextEntity save(AgentRunContextEntity context) {
            contexts.put(context.getTraceId(), context);
            return context;
        }

        @Override
        public Optional<AgentRunContextEntity> find(String traceId) {
            return Optional.ofNullable(contexts.get(traceId));
        }

        @Override
        public void delete(String traceId) {
            contexts.remove(traceId);
        }

        @Override
        public void deleteBySessionId(String sessionId) {
            contexts.values().removeIf(item -> sessionId.equals(item.getSessionId()));
        }
    }

    private static class FakeChatModel implements ChatLanguageModel {
        final String reply;
        int calls;

        FakeChatModel(String reply) {
            this.reply = reply;
        }

        @Override
        public Response<AiMessage> generate(List<ChatMessage> messages) {
            calls++;
            return Response.from(AiMessage.from(reply));
        }
    }

    private static class FakeRetrievalService extends InterviewRetrievalAgentService {
        FakeRetrievalService() {
            super(null);
        }

        @Override
        public InterviewRetrievalResult retrieveForTurn(InterviewPlan plan,
                                                        int currentQuestionOrder,
                                                        String userMessage,
                                                        String company,
                                                        String department) {
            InterviewRetrievalResult result = new InterviewRetrievalResult();
            result.setFocusedCategory("通用");
            result.setRetrievalReason("test retrieval");
            result.setSnippets(List.of("Redis 缓存一致性片段"));
            return result;
        }

        @Override
        public String formatForPrompt(InterviewRetrievalResult retrievalResult) {
            return "";
        }
    }

    private static class NoopTraceService extends AgentRunTraceService {
        NoopTraceService() {
            super(null);
        }

        @Override
        public void record(String traceId,
                           String surface,
                           String sessionId,
                           String agentName,
                           String phase,
                           String userMessage,
                           String requestJson,
                           String responseJson,
                           String status,
                           String errorMessage,
                           long latencyMs) {
            // no-op for unit tests
        }
    }
}
