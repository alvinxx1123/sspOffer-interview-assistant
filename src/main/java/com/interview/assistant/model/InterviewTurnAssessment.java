package com.interview.assistant.model;

import java.util.ArrayList;
import java.util.List;

/**
 * 评分子 Agent 产出的内部草稿，不直接暴露给用户。
 */
public class InterviewTurnAssessment {

    private String overallSignal;
    private List<String> missingPoints = new ArrayList<>();
    private List<String> recommendedFollowupFocus = new ArrayList<>();
    private boolean canAdvance;

    public String getOverallSignal() {
        return overallSignal;
    }

    public void setOverallSignal(String overallSignal) {
        this.overallSignal = overallSignal;
    }

    public List<String> getMissingPoints() {
        return missingPoints;
    }

    public void setMissingPoints(List<String> missingPoints) {
        this.missingPoints = missingPoints != null ? missingPoints : new ArrayList<>();
    }

    public List<String> getRecommendedFollowupFocus() {
        return recommendedFollowupFocus;
    }

    public void setRecommendedFollowupFocus(List<String> recommendedFollowupFocus) {
        this.recommendedFollowupFocus = recommendedFollowupFocus != null ? recommendedFollowupFocus : new ArrayList<>();
    }

    public boolean isCanAdvance() {
        return canAdvance;
    }

    public void setCanAdvance(boolean canAdvance) {
        this.canAdvance = canAdvance;
    }
}
