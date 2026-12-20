package com.interview.assistant.model;

import java.util.ArrayList;
import java.util.List;

/**
 * 结构化面试计划：用于把题单文本转成可持续追问的面试主线。
 */
public class InterviewPlan {

    private String company;
    private String department;
    private String candidateProfile;
    private String summary;
    private List<QuestionPlanItem> items = new ArrayList<>();

    public String getCompany() {
        return company;
    }

    public void setCompany(String company) {
        this.company = company;
    }

    public String getDepartment() {
        return department;
    }

    public void setDepartment(String department) {
        this.department = department;
    }

    public String getCandidateProfile() {
        return candidateProfile;
    }

    public void setCandidateProfile(String candidateProfile) {
        this.candidateProfile = candidateProfile;
    }

    public String getSummary() {
        return summary;
    }

    public void setSummary(String summary) {
        this.summary = summary;
    }

    public List<QuestionPlanItem> getItems() {
        return items;
    }

    public void setItems(List<QuestionPlanItem> items) {
        this.items = items != null ? items : new ArrayList<>();
    }

    public static class QuestionPlanItem {
        private int order;
        private String category;
        private String question;
        private String objective;
        private List<String> expectedSignals = new ArrayList<>();
        private List<String> followupDirections = new ArrayList<>();

        public int getOrder() {
            return order;
        }

        public void setOrder(int order) {
            this.order = order;
        }

        public String getCategory() {
            return category;
        }

        public void setCategory(String category) {
            this.category = category;
        }

        public String getQuestion() {
            return question;
        }

        public void setQuestion(String question) {
            this.question = question;
        }

        public String getObjective() {
            return objective;
        }

        public void setObjective(String objective) {
            this.objective = objective;
        }

        public List<String> getExpectedSignals() {
            return expectedSignals;
        }

        public void setExpectedSignals(List<String> expectedSignals) {
            this.expectedSignals = expectedSignals != null ? expectedSignals : new ArrayList<>();
        }

        public List<String> getFollowupDirections() {
            return followupDirections;
        }

        public void setFollowupDirections(List<String> followupDirections) {
            this.followupDirections = followupDirections != null ? followupDirections : new ArrayList<>();
        }
    }
}
