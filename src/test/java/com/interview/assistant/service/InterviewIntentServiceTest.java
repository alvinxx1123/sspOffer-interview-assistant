package com.interview.assistant.service;

import com.interview.assistant.model.InterviewState.UserIntent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class InterviewIntentServiceTest {

    private final InterviewIntentService service = new InterviewIntentService();

    @Test
    void shouldDetectCommonInterviewIntents() {
        assertEquals(UserIntent.ASK_FOR_ANSWER, service.detectIntent("我不会这题，直接讲解一下吧"));
        assertEquals(UserIntent.ASK_FOR_HINT, service.detectIntent("先给我一点提示"));
        assertEquals(UserIntent.SWITCH_QUESTION, service.detectIntent("我们换下一题"));
        assertEquals(UserIntent.END_SESSION, service.detectIntent("今天先结束面试吧"));
        assertEquals(UserIntent.ANSWER, service.detectIntent("我会先从缓存一致性开始分析"));
    }
}
