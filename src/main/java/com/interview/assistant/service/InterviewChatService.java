package com.interview.assistant.service;

import com.interview.assistant.config.PromptTemplates;
import com.interview.assistant.entity.InterviewChatMessage;
import com.interview.assistant.entity.InterviewChatSession;
import com.interview.assistant.model.AgentRuntimeOptions;
import com.interview.assistant.model.AgentRunState;
import com.interview.assistant.model.AgentStateGraph;
import com.interview.assistant.model.InterviewPlan;
import com.interview.assistant.model.InterviewState;
import com.interview.assistant.model.InterviewState.Mode;
import com.interview.assistant.model.InterviewState.UserIntent;
import dev.langchain4j.data.message.AiMessage;
import com.interview.assistant.repository.AgentRunTraceRepository;
import com.interview.assistant.repository.InterviewChatMessageRepository;
import com.interview.assistant.repository.InterviewChatSessionRepository;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Service;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 面试深挖问题后的上下文探讨聊天服务，支持按会话记忆；会话恢复时从 DB 灌回最近 N 条消息，兼顾不丢记忆与上下文上限。
 */
@Service
public class InterviewChatService {

    /** 从 DB 恢复会话时最多灌回的消息条数（user+assistant 各算一条），避免上下文过长 */
    private static final int MAX_RESTORE_MESSAGES = 20;

    private final InterviewChatSessionRepository sessionRepository;
    private final InterviewChatMessageRepository messageRepository;
    private final AgentRunTraceRepository traceRepository;
    private final InterviewCoachingService coachingService;
    private final SkillPackService skillPackService;
    private final InterviewPlanService interviewPlanService;
    private final InterviewFlowPolicyService interviewFlowPolicyService;
    private final InterviewerOrchestratorService interviewerOrchestratorService;
    private final InterviewTurnService turnService;

    /** sessionId -> 会话上下文（含记忆和面试背景） */
    private final Map<String, InterviewSession> sessions = new ConcurrentHashMap<>();

    public InterviewChatService(InterviewChatSessionRepository sessionRepository,
                               InterviewChatMessageRepository messageRepository,
                               AgentRunTraceRepository traceRepository,
                               InterviewCoachingService coachingService,
                               SkillPackService skillPackService,
                               InterviewPlanService interviewPlanService,
                               InterviewFlowPolicyService interviewFlowPolicyService,
                               InterviewerOrchestratorService interviewerOrchestratorService,
                               InterviewTurnService turnService) {
        this.sessionRepository = sessionRepository;
        this.messageRepository = messageRepository;
        this.traceRepository = traceRepository;
        this.coachingService = coachingService;
        this.skillPackService = skillPackService;
        this.interviewPlanService = interviewPlanService;
        this.interviewFlowPolicyService = interviewFlowPolicyService;
        this.interviewerOrchestratorService = interviewerOrchestratorService;
        this.turnService = turnService;
    }

    @Transactional
    public InterviewChatSession createSessionSnapshot(String sessionId, String questions, String resume, Long resumeId,
                                                      String company, String department, String position,
                                                      String interviewStage, String interviewMode) {
        return createSessionSnapshot(sessionId, questions, resume, resumeId, company, department, position,
                interviewStage, interviewMode, null, null);
    }

    @Transactional
    public InterviewChatSession createSessionSnapshot(String sessionId, String questions, String resume, Long resumeId,
                                                      String company, String department, String position,
                                                      String interviewStage, String interviewMode,
                                                      Long experienceId, Long questionId) {
        if (sessionId == null || sessionId.isBlank()) {
            throw new IllegalArgumentException("sessionId 不能为空");
        }
        InterviewChatSession existing = sessionRepository.findBySessionId(sessionId).orElse(null);
        if (existing != null) return existing;
        InterviewChatSession snapshot = new InterviewChatSession();
        snapshot.setSessionId(sessionId);
        snapshot.setQuestions(questions != null ? questions : "");
        snapshot.setResume(resume != null && resume.length() > 5000 ? resume.substring(0, 5000) + "..." : resume);
        snapshot.setResumeId(resumeId);
        snapshot.setCompany(company);
        snapshot.setDepartment(department);
        snapshot.setPosition(position);
        snapshot.setInterviewStage(interviewStage);
        snapshot.setInterviewMode(interviewMode != null && !interviewMode.isBlank() ? interviewMode : "FORMAL");
        snapshot.setExperienceId(experienceId);
        snapshot.setQuestionId(questionId);
        InterviewPlan plan = interviewPlanService.buildPlan(company, department, resume, questions);
        InterviewState state = interviewFlowPolicyService.initializeState(sessionId, plan);
        snapshot.setPlanJson(interviewPlanService.toJson(plan));
        snapshot.setStateJson(interviewPlanService.toStateJson(state));
        snapshot.setCurrentQuestionOrder(state.getCurrentQuestionOrder());
        return sessionRepository.save(snapshot);
    }

    public String chat(String sessionId, String userMessage, String questions, String resume, String company, String department) {
        return chatWithRuntime(sessionId, userMessage, questions, resume, company, department, AgentRuntimeOptions.none()).reply();
    }

    public ChatRuntimeResult chatWithRuntime(String sessionId,
                                             String userMessage,
                                             String questions,
                                             String resume,
                                             String company,
                                             String department,
                                             AgentRuntimeOptions runtimeOptions) {
        return chatWithRuntime(null, sessionId, userMessage, questions, resume, company, department, runtimeOptions);
    }

    public ChatRuntimeResult chatWithRuntime(String turnId,
                                             String sessionId,
                                             String userMessage,
                                             String questions,
                                             String resume,
                                             String company,
                                             String department,
                                             AgentRuntimeOptions runtimeOptions) {
        if (sessionId == null || sessionId.isBlank()) {
            throw new IllegalArgumentException("sessionId 不能为空");
        }
        if (userMessage == null || userMessage.isBlank()) {
            throw new IllegalArgumentException("userMessage 不能为空");
        }
        boolean idempotent = turnId != null && !turnId.isBlank();
        String effectiveTurnId = idempotent ? turnId.trim() : UUID.randomUUID().toString();
        if (idempotent) {
            ChatRuntimeResult replay = replayCompletedTurn(sessionId, effectiveTurnId);
            if (replay != null) return replay;
        }

        InterviewSession session = sessions.computeIfAbsent(sessionId, id -> buildOrRestoreSession(id, questions, resume, company, department));

        synchronized (session) {
            UserIntent previousIntent = session.state != null ? session.state.getLastUserIntent() : null;
            int previousQuestionOrder = session.state != null ? session.state.getCurrentQuestionOrder() : 0;
            if (idempotent) {
                ChatRuntimeResult replay = replayCompletedTurn(sessionId, effectiveTurnId);
                if (replay != null) return replay;
            }
            var inputMessages = new java.util.ArrayList<>(session.memory.messages());
            inputMessages.add(UserMessage.from(userMessage));
            InterviewState workingState = interviewPlanService.fromStateJson(interviewPlanService.toStateJson(session.state));
            var result = interviewerOrchestratorService.generateReply(
                    session.systemContext,
                    session.plan,
                    workingState,
                    userMessage,
                    session.resume,
                    session.company,
                    session.department,
                    inputMessages,
                    runtimeOptions != null ? runtimeOptions : AgentRuntimeOptions.none()
            );
            String text = result.reply();
            AgentRunState runState = result.runState();
            if (runState != null && (runState.getStatus() == AgentRunState.Status.PAUSED
                    || runState.getStatus() == AgentRunState.Status.WAITING_APPROVAL)) {
                return new ChatRuntimeResult(text, result.state(), runState);
            }
            InterviewState state = result.state();
            persistMessage(sessionId, userMessage, text, session.questions, session.resume,
                    session.company, session.department, session.plan, state.getCurrentQuestionOrder(), state,
                    effectiveTurnId);
            boolean hintUsed = (previousIntent == UserIntent.ASK_FOR_HINT || previousIntent == UserIntent.ASK_FOR_ANSWER)
                    && previousQuestionOrder == result.answeredQuestionOrder();
            recordTurn(sessionId, effectiveTurnId, session.plan, userMessage, result, hintUsed);
            session.state = state;
            session.currentQuestionOrder = state.getCurrentQuestionOrder();
            session.memory.add(UserMessage.from(userMessage));
            session.memory.add(AiMessage.from(text));
            if (state.getMode() == Mode.ENDED) {
                finalizeEndedSession(sessionId);
                sessions.remove(sessionId);
            }
            return new ChatRuntimeResult(text, state, runState);
        }
    }

    @Transactional
    public ChatRuntimeResult resumeRuntime(String traceId, boolean approved) {
        if (traceId == null || traceId.isBlank()) {
            throw new IllegalArgumentException("traceId 不能为空");
        }
        var result = interviewerOrchestratorService.resume(traceId, approved, (input, done) -> {
            InterviewState state = done.state();
            String sessionId = state.getSessionId();
            InterviewSession cached = sessions.get(sessionId);
            InterviewChatSession stored = sessionRepository.findBySessionId(sessionId).orElse(null);
            String questions = stored != null ? stored.getQuestions()
                    : cached != null ? cached.questions : formatQuestions(input.plan());
            persistMessage(sessionId, input.userMessage(), done.reply(), questions, input.resume(),
                    input.company(), input.department(), input.plan(), state.getCurrentQuestionOrder(), state, null);
            recordTurn(sessionId, null, input.plan(), input.userMessage(), done, false);
            sessions.remove(sessionId);
        });
        InterviewState finalState = result.state();
        if (finalState != null && finalState.getMode() == Mode.ENDED) {
            runAfterCommit(() -> finalizeEndedSession(finalState.getSessionId()));
        }
        return new ChatRuntimeResult(result.reply(), finalState, result.runState());
    }

    private ChatRuntimeResult replayCompletedTurn(String sessionId, String turnId) {
        List<InterviewChatMessage> messages = messageRepository
                .findBySession_SessionIdAndTurnIdOrderByIdAsc(sessionId, turnId);
        for (int i = messages.size() - 1; i >= 0; i--) {
            InterviewChatMessage message = messages.get(i);
            if (!"assistant".equals(message.getRole())) continue;
            InterviewChatSession stored = sessionRepository.findBySessionId(sessionId).orElse(null);
            InterviewState state = stored != null
                    ? interviewPlanService.fromStateJson(stored.getStateJson())
                    : null;
            return new ChatRuntimeResult(message.getContent(), state, null);
        }
        return null;
    }

    private void recordTurn(String sessionId, String turnId, InterviewPlan plan, String userMessage,
                            InterviewerOrchestratorService.OrchestratorResult result, boolean hintUsed) {
        if (turnService == null || result == null || result.state() == null) return;
        if (result.state().getLastUserIntent() != UserIntent.ANSWER) return;
        int order = result.answeredQuestionOrder();
        if (order <= 0) order = result.state().getCurrentQuestionOrder();
        String question = interviewerOrchestratorService.summarizeCurrentQuestion(plan, order);
        turnService.record(sessionId, turnId, order, question, userMessage, result.reply(),
                result.assessment(), hintUsed);
    }

    private String formatQuestions(InterviewPlan plan) {
        return plan == null ? "" : plan.getItems().stream()
                .map(item -> item.getOrder() + ". " + item.getQuestion())
                .collect(java.util.stream.Collectors.joining("\n"));
    }

    public List<com.interview.assistant.entity.InterviewTurn> listTurns(String sessionId) {
        return turnService != null ? turnService.list(sessionId) : List.of();
    }

    public AgentRunState pendingRunState(String traceId) {
        return interviewerOrchestratorService.pendingRunState(traceId);
    }

    public AgentStateGraph stateGraph() {
        return interviewerOrchestratorService.stateGraph();
    }

    private void persistMessage(String sessionId, String userContent, String aiContent, String questions, String resume,
                                String company, String department, InterviewPlan plan, Integer currentQuestionOrder,
                                InterviewState state, String turnId) {
        String messageTurnId = turnId != null && !turnId.isBlank() ? turnId : UUID.randomUUID().toString();
        InterviewChatSession dbSession = sessionRepository.findBySessionId(sessionId).orElseGet(() -> {
            InterviewChatSession s = new InterviewChatSession();
            s.setSessionId(sessionId);
            s.setQuestions(questions);
            s.setResume(resume != null && resume.length() > 5000 ? resume.substring(0, 5000) + "..." : resume);
            s.setCompany(company);
            s.setDepartment(department);
            if (plan != null) {
                s.setPlanJson(interviewPlanService.toJson(plan));
            }
            s.setCurrentQuestionOrder(currentQuestionOrder);
            s.setStateJson(interviewPlanService.toStateJson(state));
            return sessionRepository.save(s);
        });
        if ((dbSession.getPlanJson() == null || dbSession.getPlanJson().isBlank()) && plan != null) {
            dbSession.setPlanJson(interviewPlanService.toJson(plan));
        }
        dbSession.setCurrentQuestionOrder(currentQuestionOrder);
        dbSession.setStateJson(interviewPlanService.toStateJson(state));
        sessionRepository.save(dbSession);

        int order = messageRepository.findBySession_IdOrderBySortOrderAscIdAsc(dbSession.getId()).size();
        InterviewChatMessage userMsg = new InterviewChatMessage();
        userMsg.setSession(dbSession);
        userMsg.setRole("user");
        userMsg.setContent(userContent);
        userMsg.setSortOrder(order++);
        userMsg.setTurnId(messageTurnId);
        messageRepository.save(userMsg);

        InterviewChatMessage aiMsg = new InterviewChatMessage();
        aiMsg.setSession(dbSession);
        aiMsg.setRole("assistant");
        aiMsg.setContent(aiContent);
        aiMsg.setSortOrder(order);
        aiMsg.setTurnId(messageTurnId);
        messageRepository.save(aiMsg);
    }

    /**
     * 聊天请求显式携带 questionId 时，将其绑定到尚未开始的会话快照。
     * 已开始或已绑定其他题目的会话拒绝变更，避免同一场面试静默换题。
     */
    @Transactional
    public void bindQuestionReference(String sessionId, Long experienceId, Long questionId, String questionText) {
        if (sessionId == null || sessionId.isBlank() || questionId == null) return;
        InterviewChatSession session = sessionRepository.findBySessionId(sessionId).orElse(null);
        if (session == null) return;
        if (session.getQuestionId() != null && !session.getQuestionId().equals(questionId)) {
            throw new IllegalArgumentException("questionId 与当前会话绑定的题目不一致");
        }
        if (session.getExperienceId() != null && experienceId != null
                && !session.getExperienceId().equals(experienceId)) {
            throw new IllegalArgumentException("experienceId 与当前会话绑定的面经不一致");
        }
        if (session.getQuestionId() != null) return;
        if (!session.getMessages().isEmpty()) {
            throw new IllegalArgumentException("会话已开始，不能再绑定练习题目");
        }
        session.setExperienceId(experienceId != null ? experienceId : session.getExperienceId());
        session.setQuestionId(questionId);
        if (questionText != null && !questionText.isBlank()) {
            session.setQuestions(questionText);
            InterviewPlan plan = interviewPlanService.buildPlan(
                    session.getCompany(), session.getDepartment(), session.getResume(), questionText);
            session.setPlanJson(interviewPlanService.toJson(plan));
            InterviewState state = interviewFlowPolicyService.initializeState(sessionId, plan);
            session.setStateJson(interviewPlanService.toStateJson(state));
            session.setCurrentQuestionOrder(state.getCurrentQuestionOrder());
        }
        sessionRepository.save(session);
        sessions.remove(sessionId);
    }

    public void endSession(String sessionId, String questions, String resume, String company, String department) {
        InterviewChatSession dbSession = sessionRepository.findBySessionId(sessionId).orElseGet(() -> {
            InterviewChatSession s = new InterviewChatSession();
            s.setSessionId(sessionId);
            s.setQuestions(questions);
            s.setResume(resume != null && resume.length() > 5000 ? resume.substring(0, 5000) + "..." : resume);
            s.setCompany(company);
            s.setDepartment(department);
            InterviewPlan plan = interviewPlanService.buildPlan(company, department, resume, questions);
            s.setPlanJson(interviewPlanService.toJson(plan));
            InterviewState state = interviewFlowPolicyService.initializeState(sessionId, plan);
            s.setCurrentQuestionOrder(state.getCurrentQuestionOrder());
            s.setStateJson(interviewPlanService.toStateJson(state));
            return sessionRepository.save(s);
        });
        if ((dbSession.getPlanJson() == null || dbSession.getPlanJson().isBlank()) && questions != null && !questions.isBlank()) {
            InterviewPlan plan = interviewPlanService.buildPlan(company, department, resume, questions);
            dbSession.setPlanJson(interviewPlanService.toJson(plan));
            if (dbSession.getCurrentQuestionOrder() == null) {
                InterviewState state = interviewFlowPolicyService.initializeState(sessionId, plan);
                dbSession.setCurrentQuestionOrder(state.getCurrentQuestionOrder());
                dbSession.setStateJson(interviewPlanService.toStateJson(state));
            }
        }
        if (finalizeSession(dbSession)) {
            sessions.remove(sessionId);
        }
    }

    private boolean finalizeSession(InterviewChatSession dbSession) {
        if (dbSession.getEndedAt() != null) return false;
        dbSession.setEndedAt(java.time.LocalDateTime.now());
        if (dbSession.getReportStatus() == null) {
            dbSession.setReportStatus(InterviewCoachingService.REPORT_PENDING);
            dbSession.setReportError(null);
        }
        sessionRepository.save(dbSession);
        // 异步生成本场面试报告（评分/总结/历史对比）
        coachingService.generateSessionReportAsync(dbSession.getSessionId());
        return true;
    }

    private void finalizeEndedSession(String sessionId) {
        sessionRepository.findBySessionId(sessionId).ifPresent(this::finalizeSession);
    }

    private void runAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    @Transactional
    public void retrySessionReport(String sessionId) {
        InterviewChatSession session = sessionRepository.findBySessionId(sessionId).orElse(null);
        if (session == null) throw new IllegalArgumentException("会话不存在");
        if (session.getEndedAt() == null) throw new IllegalArgumentException("面试尚未结束");
        if (InterviewCoachingService.REPORT_GENERATING.equals(session.getReportStatus())) {
            throw new IllegalStateException("报告正在生成中");
        }
        session.setReportStatus(InterviewCoachingService.REPORT_PENDING);
        session.setReportError(null);
        session.setReportSummary(null);
        sessionRepository.save(session);
        coachingService.generateSessionReportAsync(sessionId);
    }

    public void deleteSession(String sessionId) {
        sessionRepository.findBySessionId(sessionId).ifPresent(s -> {
            sessions.remove(sessionId);
            sessionRepository.delete(s);
            if (traceRepository != null) traceRepository.deleteBySessionId(sessionId);
            if (turnService != null) turnService.deleteBySession(sessionId);
            interviewerOrchestratorService.deletePendingRunsBySession(sessionId);
        });
    }

    @Transactional
    public void deleteSessionById(Long id) {
        sessionRepository.findById(id).ifPresent(s -> {
            sessions.remove(s.getSessionId());
            sessionRepository.delete(s);
            if (traceRepository != null) traceRepository.deleteBySessionId(s.getSessionId());
            if (turnService != null) turnService.deleteBySession(s.getSessionId());
            interviewerOrchestratorService.deletePendingRunsBySession(s.getSessionId());
        });
    }

    @Transactional
    public InterviewChatSession getSessionById(Long id) {
        return sessionRepository.findById(id)
                .map(s -> {
                    s.getMessages().size();
                    return coachingService.ensureComparisonInReport(s);
                })
                .orElse(null);
    }

    public List<InterviewChatSession> listSessions() {
        return sessionRepository.findAllByOrderByCreatedAtDesc();
    }

    @Transactional
    public InterviewChatSession getSession(String sessionId) {
        return sessionRepository.findBySessionId(sessionId)
                .map(s -> {
                    s.getMessages().size(); // 触发懒加载
                    return coachingService.ensureComparisonInReport(s);
                })
                .orElse(null);
    }

    /** 新建或从 DB 恢复会话：若有历史消息则灌回最近 MAX_RESTORE_MESSAGES 条到 memory */
    private InterviewSession buildOrRestoreSession(String sessionId, String questions, String resume, String company, String department) {
        InterviewChatSession existing = sessionRepository.findBySessionId(sessionId).orElse(null);
        if (existing != null) {
            questions = existing.getQuestions();
            resume = existing.getResume();
            company = existing.getCompany();
            department = existing.getDepartment();
        }
        StringBuilder system = new StringBuilder(PromptTemplates.CHAT_SESSION_SYSTEM);
        String flowSkill = skillPackService.getPromptAddendum("interview-flow-skill");
        if (!flowSkill.isBlank()) {
            system.append("\n\n【面试流程补充规则】\n").append(flowSkill);
        }
        if (resume != null && !resume.isBlank()) {
            system.append("\n\n【候选人简历】\n").append(resume.length() > 2000 ? resume.substring(0, 2000) + "..." : resume);
        }
        if (company != null && !company.isBlank()) {
            system.append("\n\n【本场目标】\n公司：").append(company)
                    .append("\n部门：").append(department != null ? department : "")
                    .append("\n岗位：").append(existing != null && existing.getPosition() != null ? existing.getPosition() : "")
                    .append("\n面试阶段：").append(existing != null && existing.getInterviewStage() != null ? existing.getInterviewStage() : "");
        }
        MessageWindowChatMemory memory = MessageWindowChatMemory.withMaxMessages(MAX_RESTORE_MESSAGES);
        InterviewPlan plan = null;
        int currentQuestionOrder = 0;
        InterviewState state = null;
        sessionRepository.findBySessionId(sessionId).ifPresent(dbSession -> {
            List<InterviewChatMessage> all = messageRepository.findBySession_IdOrderBySortOrderAscIdAsc(dbSession.getId());
            int from = Math.max(0, all.size() - MAX_RESTORE_MESSAGES);
            for (int i = from; i < all.size(); i++) {
                InterviewChatMessage msg = all.get(i);
                if ("user".equals(msg.getRole())) {
                    memory.add(UserMessage.from(msg.getContent()));
                } else if ("assistant".equals(msg.getRole())) {
                    memory.add(AiMessage.from(msg.getContent()));
                }
            }
        });
        if (existing != null) {
            plan = interviewPlanService.fromJson(existing.getPlanJson());
            currentQuestionOrder = existing.getCurrentQuestionOrder() != null ? existing.getCurrentQuestionOrder() : 0;
            state = interviewPlanService.fromStateJson(existing.getStateJson());
            if (plan == null && existing.getQuestions() != null && !existing.getQuestions().isBlank()) {
                plan = interviewPlanService.buildPlan(existing.getCompany(), existing.getDepartment(), existing.getResume(), existing.getQuestions());
                existing.setPlanJson(interviewPlanService.toJson(plan));
                if (state == null) {
                    state = interviewFlowPolicyService.initializeState(sessionId, plan);
                    existing.setStateJson(interviewPlanService.toStateJson(state));
                }
                if (currentQuestionOrder <= 0 && state != null) {
                    currentQuestionOrder = state.getCurrentQuestionOrder();
                    existing.setCurrentQuestionOrder(currentQuestionOrder);
                }
                sessionRepository.save(existing);
            }
        }
        if (plan == null && questions != null && !questions.isBlank()) {
            plan = interviewPlanService.buildPlan(company, department, resume, questions);
        }
        if (state == null) {
            state = interviewFlowPolicyService.initializeState(sessionId, plan);
        }
        if (currentQuestionOrder <= 0) {
            currentQuestionOrder = state.getCurrentQuestionOrder();
        }
        return new InterviewSession(system.toString(), memory, plan, currentQuestionOrder, state, questions, resume, company, department);
    }

    private static class InterviewSession {
        final String systemContext;
        final MessageWindowChatMemory memory;
        final InterviewPlan plan;
        final String questions;
        final String resume;
        final String company;
        final String department;
        int currentQuestionOrder;
        InterviewState state;

        InterviewSession(String systemContext, MessageWindowChatMemory memory, InterviewPlan plan, int currentQuestionOrder, InterviewState state,
                         String questions, String resume, String company, String department) {
            this.questions = questions;
            this.resume = resume;
            this.company = company;
            this.department = department;
            this.systemContext = systemContext;
            this.memory = memory;
            this.plan = plan;
            this.currentQuestionOrder = currentQuestionOrder;
            this.state = state;
        }
    }

    public record ChatRuntimeResult(String reply, InterviewState state, AgentRunState runState) {}
}
