package com.interview.assistant.service;

import com.interview.assistant.model.InterviewPlan;
import com.interview.assistant.model.InterviewState;
import com.interview.assistant.model.InterviewState.QuestionState;
import com.interview.assistant.model.InterviewState.UserIntent;
import com.interview.assistant.model.InterviewTurnAssessment;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class InterviewFlowPolicyService {

    private static final int MAX_FOLLOWUP_ROUNDS = 2;

    public boolean shouldEnterCoachingMode(UserIntent intent) {
        return intent == UserIntent.ASK_FOR_ANSWER || intent == UserIntent.ASK_FOR_HINT;
    }

    public boolean shouldAdvanceQuestion(UserIntent intent,
                                         InterviewState state,
                                         String userMessage,
                                         InterviewPlan plan,
                                         InterviewTurnAssessment assessment) {
        if (plan == null || plan.getItems().isEmpty()) {
            return false;
        }
        if (intent == UserIntent.SWITCH_QUESTION) {
            return true;
        }
        if (state == null) {
            return false;
        }
        if (state.getCurrentFollowupRound() >= MAX_FOLLOWUP_ROUNDS) return true;
        if (assessment != null) {
            if (!assessment.getRecommendedFollowupFocus().isEmpty()) {
                return false;
            }
            if (assessment.isCanAdvance() && state.getCurrentFollowupRound() >= 1) {
                return true;
            }
        }
        if (looksLikeCannotAnswer(userMessage) && state.getCurrentFollowupRound() >= 1) {
            return true;
        }
        return false;
    }

    public InterviewState initializeState(String sessionId, InterviewPlan plan) {
        InterviewState state = new InterviewState();
        state.setSessionId(sessionId);
        state.setMode(InterviewState.Mode.INTERVIEW);
        state.setLastUserIntent(UserIntent.ANSWER);
        int initialOrder = (plan == null || plan.getItems().isEmpty()) ? 0 : 1;
        state.setCurrentQuestionOrder(initialOrder);
        state.setCurrentFollowupRound(0);
        state.setQuestionStates(initQuestionStates(plan));
        return state;
    }

    public InterviewState applyTurnDecision(InterviewState state,
                                            InterviewPlan plan,
                                            UserIntent intent,
                                            String userMessage,
                                            InterviewTurnAssessment assessment) {
        InterviewState next = state != null ? state : initializeState("", plan);
        next.setLastUserIntent(intent);
        if (intent == UserIntent.END_SESSION) {
            next.setMode(InterviewState.Mode.ENDED);
            return next;
        }
        if (shouldEnterCoachingMode(intent)) {
            next.setMode(InterviewState.Mode.COACHING);
            markQuestionTouched(next, next.getCurrentQuestionOrder(), "候选人主动请求讲解");
            return next;
        }
        next.setMode(InterviewState.Mode.INTERVIEW);
        if (next.getCurrentQuestionOrder() <= 0 && plan != null && !plan.getItems().isEmpty()) {
            next.setCurrentQuestionOrder(1);
        }
        QuestionState current = ensureQuestionState(next, next.getCurrentQuestionOrder());
        current.setStarted(true);
        current.setFollowupRounds(next.getCurrentFollowupRound());
        current.setAnswerQuality(inferAnswerQuality(userMessage));
        applyAssessment(current, assessment);
        markObservations(next, current, userMessage, assessment);

        if (shouldAdvanceQuestion(intent, next, userMessage, plan, assessment)) {
            current.setCompleted(true);
            int nextOrder = Math.min(next.getCurrentQuestionOrder() + 1, plan != null ? plan.getItems().size() : next.getCurrentQuestionOrder());
            if (nextOrder == next.getCurrentQuestionOrder()) {
                next.setMode(InterviewState.Mode.ENDED);
                return next;
            }
            next.setCurrentQuestionOrder(nextOrder);
            next.setCurrentFollowupRound(0);
            ensureQuestionState(next, next.getCurrentQuestionOrder()).setStarted(true);
        } else {
            next.setCurrentFollowupRound(next.getCurrentFollowupRound() + 1);
            current.setFollowupRounds(next.getCurrentFollowupRound());
        }
        return next;
    }

    private List<QuestionState> initQuestionStates(InterviewPlan plan) {
        List<QuestionState> states = new ArrayList<>();
        if (plan == null) {
            return states;
        }
        for (InterviewPlan.QuestionPlanItem item : plan.getItems()) {
            QuestionState state = new QuestionState();
            state.setOrder(item.getOrder());
            state.setStarted(false);
            state.setCompleted(false);
            state.setFollowupRounds(0);
            states.add(state);
        }
        return states;
    }

    private QuestionState ensureQuestionState(InterviewState state, int order) {
        for (QuestionState questionState : state.getQuestionStates()) {
            if (questionState.getOrder() == order) {
                return questionState;
            }
        }
        QuestionState questionState = new QuestionState();
        questionState.setOrder(order);
        state.getQuestionStates().add(questionState);
        return questionState;
    }

    private void markObservations(InterviewState state, QuestionState current, String userMessage, InterviewTurnAssessment assessment) {
        if (looksLikeCannotAnswer(userMessage)) {
            addIfAbsent(current.getObservations(), "当前题回答明显不完整");
            addIfAbsent(state.getGlobalObservations(), "存在回答不完整或不自信的情况");
        } else if ((userMessage != null ? userMessage.trim().length() : 0) > 80) {
            addIfAbsent(current.getObservations(), "当前题有一定展开空间");
        } else {
            addIfAbsent(current.getObservations(), "当前题回答偏简略");
        }
        if (assessment != null) {
            if ("strong".equals(assessment.getOverallSignal())) {
                addIfAbsent(current.getObservations(), "当前题整体回答质量较强");
            } else if ("weak".equals(assessment.getOverallSignal())) {
                addIfAbsent(current.getObservations(), "当前题仍有明显缺口，需要继续深挖");
                addIfAbsent(state.getGlobalObservations(), "存在关键点缺失，需要加强深挖");
            }
            for (String focus : assessment.getRecommendedFollowupFocus()) {
                addIfAbsent(current.getObservations(), "建议追问：" + focus);
            }
        }
    }

    private void markQuestionTouched(InterviewState state, int order, String observation) {
        QuestionState current = ensureQuestionState(state, order);
        current.setStarted(true);
        addIfAbsent(current.getObservations(), observation);
    }

    private String inferAnswerQuality(String userMessage) {
        if (looksLikeCannotAnswer(userMessage)) {
            return "weak";
        }
        int length = userMessage != null ? userMessage.trim().length() : 0;
        if (length >= 120) {
            return "strong";
        }
        if (length >= 40) {
            return "medium";
        }
        return "weak";
    }

    private boolean looksLikeCannotAnswer(String userMessage) {
        String text = userMessage == null ? "" : userMessage;
        return text.contains("不会")
                || text.contains("不太清楚")
                || text.contains("没了解过")
                || text.contains("忘了")
                || text.contains("不确定");
    }

    private void addIfAbsent(List<String> target, String value) {
        if (!target.contains(value)) {
            target.add(value);
        }
    }

    private void applyAssessment(QuestionState current, InterviewTurnAssessment assessment) {
        if (current == null || assessment == null) {
            return;
        }
        current.setLastOverallSignal(assessment.getOverallSignal());
        current.setLastMissingPoints(new ArrayList<>(assessment.getMissingPoints()));
        current.setLastRecommendedFollowupFocus(new ArrayList<>(assessment.getRecommendedFollowupFocus()));
    }
}
