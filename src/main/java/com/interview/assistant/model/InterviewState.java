package com.interview.assistant.model;

import java.util.ArrayList;
import java.util.List;

/**
 * 整场面试运行态：由主面试官 Agent 维护，而不是每轮临时从字符串推断。
 */
public class InterviewState {

    private String sessionId;
    private int currentQuestionOrder;
    private int currentFollowupRound;
    private Mode mode = Mode.INTERVIEW;
    private UserIntent lastUserIntent = UserIntent.ANSWER;
    private List<QuestionState> questionStates = new ArrayList<>();
    private List<String> globalObservations = new ArrayList<>();

    public enum Mode {
        INTERVIEW,
        COACHING,
        ENDED
    }

    public enum UserIntent {
        ANSWER,
        ASK_FOR_HINT,
        ASK_FOR_ANSWER,
        SWITCH_QUESTION,
        END_SESSION
    }

    public static class QuestionState {
        private int order;
        private boolean started;
        private boolean completed;
        private int followupRounds;
        private String answerQuality;
        private String lastOverallSignal;
        private List<String> lastMissingPoints = new ArrayList<>();
        private List<String> lastRecommendedFollowupFocus = new ArrayList<>();
        private List<String> observations = new ArrayList<>();

        public int getOrder() {
            return order;
        }

        public void setOrder(int order) {
            this.order = order;
        }

        public boolean isStarted() {
            return started;
        }

        public void setStarted(boolean started) {
            this.started = started;
        }

        public boolean isCompleted() {
            return completed;
        }

        public void setCompleted(boolean completed) {
            this.completed = completed;
        }

        public int getFollowupRounds() {
            return followupRounds;
        }

        public void setFollowupRounds(int followupRounds) {
            this.followupRounds = followupRounds;
        }

        public String getAnswerQuality() {
            return answerQuality;
        }

        public void setAnswerQuality(String answerQuality) {
            this.answerQuality = answerQuality;
        }

        public String getLastOverallSignal() {
            return lastOverallSignal;
        }

        public void setLastOverallSignal(String lastOverallSignal) {
            this.lastOverallSignal = lastOverallSignal;
        }

        public List<String> getLastMissingPoints() {
            return lastMissingPoints;
        }

        public void setLastMissingPoints(List<String> lastMissingPoints) {
            this.lastMissingPoints = lastMissingPoints != null ? lastMissingPoints : new ArrayList<>();
        }

        public List<String> getLastRecommendedFollowupFocus() {
            return lastRecommendedFollowupFocus;
        }

        public void setLastRecommendedFollowupFocus(List<String> lastRecommendedFollowupFocus) {
            this.lastRecommendedFollowupFocus = lastRecommendedFollowupFocus != null ? lastRecommendedFollowupFocus : new ArrayList<>();
        }

        public List<String> getObservations() {
            return observations;
        }

        public void setObservations(List<String> observations) {
            this.observations = observations != null ? observations : new ArrayList<>();
        }
    }

    public String getSessionId() {
        return sessionId;
    }

    public void setSessionId(String sessionId) {
        this.sessionId = sessionId;
    }

    public int getCurrentQuestionOrder() {
        return currentQuestionOrder;
    }

    public void setCurrentQuestionOrder(int currentQuestionOrder) {
        this.currentQuestionOrder = currentQuestionOrder;
    }

    public int getCurrentFollowupRound() {
        return currentFollowupRound;
    }

    public void setCurrentFollowupRound(int currentFollowupRound) {
        this.currentFollowupRound = currentFollowupRound;
    }

    public Mode getMode() {
        return mode;
    }

    public void setMode(Mode mode) {
        this.mode = mode;
    }

    public UserIntent getLastUserIntent() {
        return lastUserIntent;
    }

    public void setLastUserIntent(UserIntent lastUserIntent) {
        this.lastUserIntent = lastUserIntent;
    }

    public List<QuestionState> getQuestionStates() {
        return questionStates;
    }

    public void setQuestionStates(List<QuestionState> questionStates) {
        this.questionStates = questionStates != null ? questionStates : new ArrayList<>();
    }

    public List<String> getGlobalObservations() {
        return globalObservations;
    }

    public void setGlobalObservations(List<String> globalObservations) {
        this.globalObservations = globalObservations != null ? globalObservations : new ArrayList<>();
    }
}
