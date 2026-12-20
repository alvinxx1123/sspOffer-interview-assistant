package com.interview.assistant.service;

import com.interview.assistant.capability.ResumeGroundingCapability;
import com.interview.assistant.entity.InterviewChatMessage;
import com.interview.assistant.entity.InterviewChatSession;
import com.interview.assistant.entity.InterviewTurn;
import com.interview.assistant.model.AgentRuntimeOptions;
import com.interview.assistant.model.InterviewPlan;
import com.interview.assistant.model.InterviewState;
import com.interview.assistant.model.InterviewTurnAssessment;
import com.interview.assistant.repository.AgentRunTraceRepository;
import com.interview.assistant.repository.InterviewChatMessageRepository;
import com.interview.assistant.repository.InterviewChatSessionRepository;
import com.interview.assistant.service.InterviewerOrchestratorService.OrchestratorResult;
import com.interview.assistant.service.InterviewerOrchestratorService.ResumeInput;
import dev.langchain4j.data.message.ChatMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.time.LocalDateTime;
import java.util.function.BiConsumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

class InterviewChatServiceTest {

    private InterviewChatSessionRepository sessionRepository;
    private InterviewChatMessageRepository messageRepository;
    private AgentRunTraceRepository traceRepository;
    private int deletedTraceSessions;
    private CapturingCoachingService coachingService;
    private CapturingTurnService turnService;
    private ScriptedOrchestrator orchestrator;
    private InterviewPlanService planService;
    private InterviewFlowPolicyService flowPolicy;
    private InterviewChatService service;
    private Map<String, InterviewChatSession> sessions;
    private Map<String, List<InterviewChatMessage>> messages;

    @BeforeEach
    void setUp() {
        sessions = new HashMap<>();
        messages = new HashMap<>();
        sessionRepository = proxy(InterviewChatSessionRepository.class, this::handleSessionRepository);
        messageRepository = proxy(InterviewChatMessageRepository.class, this::handleMessageRepository);
        traceRepository = proxy(AgentRunTraceRepository.class, (proxy, method, args) -> {
            if (method.getDeclaringClass() == Object.class) return objectMethod(proxy, method, args);
            if ("deleteBySessionId".equals(method.getName())) {
                if ("s1".equals(args[0])) deletedTraceSessions++;
                return null;
            }
            return defaultValue(method.getReturnType());
        });
        coachingService = new CapturingCoachingService();
        turnService = new CapturingTurnService();
        orchestrator = new ScriptedOrchestrator();
        planService = new InterviewPlanService(new ResumeGroundingCapability());
        flowPolicy = new InterviewFlowPolicyService();

        service = new InterviewChatService(sessionRepository, messageRepository, traceRepository,
                coachingService, new SkillPackService(new SkillRegistryService()), planService, flowPolicy, orchestrator,
                turnService);
    }

    @Test
    void retryAfterModelFailureShouldNotDuplicateUserMessageOrProgress() {
        InterviewState state = state("s1");
        orchestrator.result = new OrchestratorResult("继续追问消息重试。", state, null);
        orchestrator.failNextCall = true;

        try {
            service.chatWithRuntime("turn-1", "s1", "我解决了消息重试问题", "", "", "字节", "后端",
                    AgentRuntimeOptions.none());
        } catch (IllegalStateException ignored) {
            // First attempt fails before persistence.
        }
        service.chatWithRuntime("turn-1", "s1", "我解决了消息重试问题", "", "", "字节", "后端",
                AgentRuntimeOptions.none());

        assertEquals(2, orchestrator.inputs.size());
        assertEquals(1, orchestrator.inputs.get(0).size());
        assertEquals(1, orchestrator.inputs.get(1).size(), "失败的重试不能把同一条回答加入上下文两次");
        assertEquals(2, messages.get("s1").size(), "成功的一轮只保存一组问答");
        assertEquals(1, turnService.turns.size(), "失败重试只产生一个有效问答轮次");
        assertEquals("我解决了消息重试问题", turnService.turns.get(0).getAnswer());
    }

    @Test
    void createSnapshotShouldPersistQuestionsAndTarget() {
        InterviewChatSession snapshot = service.createSessionSnapshot("snap-1", "1. 第一题", "我的简历",
                9L, "腾讯", "WXG", "后端开发", "一面", "FORMAL");

        assertEquals("snap-1", snapshot.getSessionId());
        assertEquals("我的简历", snapshot.getResume());
        assertEquals("WXG", snapshot.getDepartment());
        assertEquals("后端开发", snapshot.getPosition());
        assertEquals("一面", snapshot.getInterviewStage());
        assertEquals("FORMAL", snapshot.getInterviewMode());
        assertEquals(9L, snapshot.getResumeId());
        assertTrue(snapshot.getPlanJson().contains("第一题"));
        assertTrue(snapshot.getStateJson().contains("snap-1"));
        assertEquals(snapshot.getId(),
                service.createSessionSnapshot("snap-1", "1. 另一题", "", null, "", "", "", "", "QUICK").getId(),
                "重复创建同一 session 不应覆盖已有快照");
    }

    @Test
    void snapshotShouldPersistPracticeQuestionReference() {
        InterviewChatSession snapshot = service.createSessionSnapshot("snap-focus", "1. [八股] 精确题目", "我的简历",
                9L, "腾讯", "WXG", "后端开发", "一面", "FOCUS", 12L, 100L);

        assertEquals(12L, snapshot.getExperienceId());
        assertEquals(100L, snapshot.getQuestionId());
        assertTrue(snapshot.getPlanJson().contains("精确题目"));
    }

    @Test
    void bindQuestionReferenceShouldBindEmptySessionAndRejectSwitch() {
        service.createSessionSnapshot("snap-bind", "1. 旧题目", "", null, "", "", "", "", "QUICK");

        service.bindQuestionReference("snap-bind", 7L, 100L, "1. [八股] 新题目");

        InterviewChatSession bound = sessions.get("snap-bind");
        assertEquals(7L, bound.getExperienceId());
        assertEquals(100L, bound.getQuestionId());
        assertTrue(bound.getPlanJson().contains("新题目"));
        assertThrows(IllegalArgumentException.class,
                () -> service.bindQuestionReference("snap-bind", 7L, 101L, "1. 另一题"));
    }

    @Test
    void retryWithSameTurnIdShouldReplayStoredReplyWithoutCallingModel() {
        InterviewState state = state("s1");
        InterviewChatSession stored = new InterviewChatSession();
        stored.setSessionId("s1");
        stored.setStateJson(planService.toStateJson(state));
        sessions.put("s1", stored);
        InterviewChatMessage reply = new InterviewChatMessage();
        reply.setRole("assistant");
        reply.setContent("已保存的回复");
        reply.setTurnId("turn-1");
        messages.put("s1", List.of(reply));

        var result = service.chatWithRuntime("turn-1", "s1", "同一条回答", "", "", "字节", "后端",
                AgentRuntimeOptions.none());

        assertEquals("已保存的回复", result.reply());
        assertTrue(orchestrator.inputs.isEmpty(), "重复 turnId 不应再次调用模型");
    }

    @Test
    void endedStateShouldCloseSessionAndStartReportExactlyOnce() {
        InterviewState ended = state("s1");
        ended.setMode(InterviewState.Mode.ENDED);
        orchestrator.result = new OrchestratorResult("本场模拟已结束。", ended, null);

        service.chatWithRuntime("turn-end", "s1", "结束面试", "", "", "字节", "后端",
                AgentRuntimeOptions.none());

        InterviewChatSession stored = sessions.get("s1");
        assertNotNull(stored);
        assertNotNull(stored.getEndedAt());
        assertEquals(InterviewCoachingService.REPORT_PENDING, stored.getReportStatus());
        assertEquals(1, coachingService.reportCalls);
    }

    @Test
    void retryReportShouldMoveFailedReportBackToPending() {
        InterviewChatSession stored = new InterviewChatSession();
        stored.setId(5L);
        stored.setSessionId("s1");
        stored.setEndedAt(LocalDateTime.now());
        stored.setReportStatus(InterviewCoachingService.REPORT_FAILED);
        stored.setReportError("synthetic failure");
        sessions.put("s1", stored);

        service.retrySessionReport("s1");

        assertEquals(InterviewCoachingService.REPORT_PENDING, stored.getReportStatus());
        assertEquals(null, stored.getReportError());
        assertEquals(1, coachingService.reportCalls);
    }

    @Test
    void resumeShouldPersistReplyAndFinalizeEndedSession() {
        InterviewPlan plan = planService.buildPlan("字节", "后端", "", "1. 第一题");
        InterviewState ended = flowPolicy.initializeState("s-resume", plan);
        ended.setMode(InterviewState.Mode.ENDED);
        orchestrator.resumePlan = plan;
        orchestrator.resumeState = ended;

        var result = service.resumeRuntime("trace-1", false);

        assertEquals("已结束。", result.reply());
        assertEquals(2, messages.get("s-resume").size(), "恢复完成后必须保存完整的问答");
        assertNotNull(sessions.get("s-resume").getEndedAt());
        assertEquals(1, coachingService.reportCalls);
    }

    @Test
    void deletingSessionShouldDeleteAssociatedTraces() {
        InterviewChatSession stored = new InterviewChatSession();
        stored.setId(7L);
        stored.setSessionId("s1");
        sessions.put("s1", stored);

        service.deleteSession("s1");

        assertEquals(1, deletedTraceSessions);
        assertEquals(1, turnService.deletedSessions);
        assertEquals(1, orchestrator.pendingRunsDeleted);
        assertTrue(messages.getOrDefault("s1", List.of()).isEmpty());
    }

    private InterviewState state(String sessionId) {
        InterviewPlan plan = planService.buildPlan("字节", "后端", "", "1. 第一题\n2. 第二题");
        return flowPolicy.initializeState(sessionId, plan);
    }

    private Object handleSessionRepository(Object proxy, java.lang.reflect.Method method, Object[] args) {
        if (method.getDeclaringClass() == Object.class) return objectMethod(proxy, method, args);
        return switch (method.getName()) {
            case "findBySessionId" -> Optional.ofNullable(sessions.get((String) args[0]));
            case "save" -> {
                InterviewChatSession session = (InterviewChatSession) args[0];
                if (session.getId() == null) session.setId((long) (sessions.size() + 1));
                sessions.put(session.getSessionId(), session);
                yield session;
            }
            case "delete" -> null;
            default -> defaultValue(method.getReturnType());
        };
    }

    private Object handleMessageRepository(Object proxy, java.lang.reflect.Method method, Object[] args) {
        if (method.getDeclaringClass() == Object.class) return objectMethod(proxy, method, args);
        return switch (method.getName()) {
            case "findBySession_IdOrderBySortOrderAscIdAsc" -> List.of();
            case "findBySession_SessionIdAndTurnIdOrderByIdAsc" ->
                    messages.getOrDefault((String) args[0], List.of()).stream()
                            .filter(message -> args[1].equals(message.getTurnId()))
                            .toList();
            case "save" -> {
                InterviewChatMessage message = (InterviewChatMessage) args[0];
                messages.computeIfAbsent(message.getSession().getSessionId(), ignored -> new ArrayList<>())
                        .add(message);
                yield message;
            }
            default -> defaultValue(method.getReturnType());
        };
    }

    private static Object objectMethod(Object proxy, java.lang.reflect.Method method, Object[] args) {
        return switch (method.getName()) {
            case "toString" -> proxy.getClass().getSimpleName();
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            default -> null;
        };
    }

    private static Object defaultValue(Class<?> type) {
        if (type == boolean.class) return false;
        if (type.isPrimitive()) return type == long.class ? 0L : 0;
        return null;
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, RepositoryHandler handler) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> handler.handle(proxy, method, args));
    }

    private interface RepositoryHandler {
        Object handle(Object proxy, java.lang.reflect.Method method, Object[] args);
    }

    private static class CapturingTurnService extends InterviewTurnService {
        private final List<InterviewTurn> turns = new ArrayList<>();
        private int deletedSessions;

        CapturingTurnService() {
            super(null, null);
        }

        @Override
        public InterviewTurn record(String sessionId, String turnId, int questionOrder, String question,
                                    String answer, String assistantReply, InterviewTurnAssessment assessment,
                                    boolean hintUsed) {
            InterviewTurn turn = new InterviewTurn();
            turn.setId((long) turns.size() + 1);
            turn.setSessionId(sessionId);
            turn.setTurnId(turnId);
            turn.setQuestionOrder(questionOrder);
            turn.setQuestion(question);
            turn.setAnswer(answer);
            turn.setAssistantReply(assistantReply);
            turns.add(turn);
            return turn;
        }

        @Override
        public void deleteBySession(String sessionId) {
            deletedSessions++;
            turns.clear();
        }
    }

    private static class CapturingCoachingService extends InterviewCoachingService {
        private int reportCalls;

        CapturingCoachingService() {
            super(null, null, null, null, null, null);
        }

        @Override
        public void generateSessionReportAsync(String sessionId) {
            reportCalls++;
        }
    }

    private static class ScriptedOrchestrator extends InterviewerOrchestratorService {
        private final List<List<ChatMessage>> inputs = new ArrayList<>();
        private OrchestratorResult result;
        private boolean failNextCall;
        private InterviewPlan resumePlan;
        private InterviewState resumeState;
        private int pendingRunsDeleted;

        ScriptedOrchestrator() {
            super(null, null, null, null, null, null, null, null, null);
        }

        @Override
        public OrchestratorResult generateReply(String systemContext, InterviewPlan plan, InterviewState state,
                                                String userMessage, String resume, String company,
                                                String department, List<ChatMessage> memoryMessages,
                                                AgentRuntimeOptions options) {
            inputs.add(List.copyOf(memoryMessages));
            if (failNextCall) {
                failNextCall = false;
                throw new IllegalStateException("synthetic timeout");
            }
            return result;
        }

        @Override
        public void deletePendingRunsBySession(String sessionId) {
            pendingRunsDeleted++;
        }

        @Override
        synchronized OrchestratorResult resume(String traceId, boolean approved,
                BiConsumer<ResumeInput, OrchestratorResult> beforeCompletion) {
            OrchestratorResult resumed = new OrchestratorResult("已结束。", resumeState, null);
            beforeCompletion.accept(new ResumeInput("我的回答", "简历", "字节", "后端", resumePlan), resumed);
            return resumed;
        }
    }
}
