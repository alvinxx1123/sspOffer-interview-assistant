package com.interview.assistant.service;

import com.interview.assistant.model.InterviewPlan;
import com.interview.assistant.model.InterviewState;
import com.interview.assistant.model.InterviewState.UserIntent;
import com.interview.assistant.model.InterviewTurnAssessment;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class InterviewFlowPolicyServiceTest {

    private final InterviewPlanService planService = new InterviewPlanService(new com.interview.assistant.capability.ResumeGroundingCapability());
    private final InterviewFlowPolicyService policyService = new InterviewFlowPolicyService();

    @Test
    void shouldInitializeStateFromPlan() {
        InterviewPlan plan = planService.buildPlan("字节", "后端", "", """
                1. 介绍实习
                2. 项目难点
                """);
        InterviewState state = policyService.initializeState("sess-1", plan);
        assertEquals(1, state.getCurrentQuestionOrder());
        assertEquals(2, state.getQuestionStates().size());
        assertEquals(InterviewState.Mode.INTERVIEW, state.getMode());
    }

    @Test
    void shouldEnterCoachingAndAdvanceByPolicy() {
        InterviewPlan plan = planService.buildPlan("字节", "后端", "", """
                1. 介绍实习
                2. 项目难点
                """);
        InterviewState state = policyService.initializeState("sess-1", plan);
        InterviewState coaching = policyService.applyTurnDecision(state, plan, UserIntent.ASK_FOR_HINT, "给点提示", null);
        assertEquals(InterviewState.Mode.COACHING, coaching.getMode());

        InterviewState state2 = policyService.initializeState("sess-2", plan);
        state2.setCurrentFollowupRound(2);
        InterviewState advanced = policyService.applyTurnDecision(state2, plan, UserIntent.ANSWER, "我觉得先这样", null);
        assertEquals(2, advanced.getCurrentQuestionOrder());
        assertEquals(0, advanced.getCurrentFollowupRound());
    }

    @Test
    void shouldUseAssessmentToDecideAdvanceOrContinue() {
        InterviewPlan plan = planService.buildPlan("字节", "后端", "", """
                1. 介绍实习
                2. 项目难点
                """);
        InterviewState state = policyService.initializeState("sess-3", plan);
        state.setCurrentFollowupRound(1);

        InterviewTurnAssessment continueAssessment = new InterviewTurnAssessment();
        continueAssessment.setOverallSignal("medium");
        continueAssessment.setCanAdvance(true);
        continueAssessment.setRecommendedFollowupFocus(java.util.List.of("继续追问技术细节"));

        InterviewState continued = policyService.applyTurnDecision(
                state,
                plan,
                UserIntent.ANSWER,
                "我先简单说一下",
                continueAssessment
        );
        assertEquals(1, continued.getCurrentQuestionOrder());
        assertEquals("medium", continued.getQuestionStates().get(0).getLastOverallSignal());
        assertFalse(continued.getQuestionStates().get(0).getLastRecommendedFollowupFocus().isEmpty());

        InterviewState state2 = policyService.initializeState("sess-4", plan);
        state2.setCurrentFollowupRound(1);
        InterviewTurnAssessment advanceAssessment = new InterviewTurnAssessment();
        advanceAssessment.setOverallSignal("strong");
        advanceAssessment.setCanAdvance(true);

        InterviewState advanced = policyService.applyTurnDecision(
                state2,
                plan,
                UserIntent.ANSWER,
                "这题我已经说清楚了",
                advanceAssessment
        );
        assertEquals(2, advanced.getCurrentQuestionOrder());
        assertEquals(0, advanced.getCurrentFollowupRound());
    }

    @Test
    void shouldEnforceFollowupLimitEvenWhenAssessmentKeepsRecommending() {
        InterviewPlan plan = planService.buildPlan("字节", "后端", "", "1. 第一题\n2. 第二题");
        InterviewState state = policyService.initializeState("sess-limit", plan);
        state.setCurrentFollowupRound(2);
        InterviewTurnAssessment assessment = new InterviewTurnAssessment();
        assessment.setOverallSignal("weak");
        assessment.setCanAdvance(false);
        assessment.setRecommendedFollowupFocus(java.util.List.of("继续深挖"));

        InterviewState next = policyService.applyTurnDecision(
                state, plan, UserIntent.ANSWER, "这部分我还不会", assessment);

        assertEquals(2, next.getCurrentQuestionOrder());
        assertEquals(0, next.getCurrentFollowupRound());
    }

    @Test
    void lastQuestionShouldMoveSessionToEndedState() {
        InterviewPlan plan = planService.buildPlan("字节", "后端", "", "1. 第一题\n2. 第二题");
        InterviewState state = policyService.initializeState("sess-end", plan);
        state.setCurrentQuestionOrder(2);
        state.setCurrentFollowupRound(2);

        InterviewState next = policyService.applyTurnDecision(
                state, plan, UserIntent.ANSWER, "这是最后一题的回答", null);

        assertEquals(InterviewState.Mode.ENDED, next.getMode());
        assertEquals(2, next.getCurrentQuestionOrder());
    }
}
