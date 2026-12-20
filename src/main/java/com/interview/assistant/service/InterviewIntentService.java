package com.interview.assistant.service;

import com.interview.assistant.model.InterviewState.UserIntent;
import org.springframework.stereotype.Service;

import java.util.Locale;

@Service
public class InterviewIntentService {

    public UserIntent detectIntent(String userMessage) {
        String text = normalize(userMessage);
        if (containsAny(text, "结束面试", "结束会话", "今天先到这", "结束吧", "先结束")) {
            return UserIntent.END_SESSION;
        }
        if (containsAny(text, "下一题", "换题", "切题", "跳过", "换一个问题", "继续下一题")) {
            return UserIntent.SWITCH_QUESTION;
        }
        if (containsAny(text, "参考答案", "直接讲解", "讲解一下", "标准答案", "我不会", "不会这题", "告诉我答案")) {
            return UserIntent.ASK_FOR_ANSWER;
        }
        if (containsAny(text, "给点提示", "提示一下", "给个思路", "给我一点提醒", "给我一点提示", "先给我一点提示")) {
            return UserIntent.ASK_FOR_HINT;
        }
        return UserIntent.ANSWER;
    }

    private boolean containsAny(String text, String... keywords) {
        for (String keyword : keywords) {
            if (text.contains(keyword.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private String normalize(String text) {
        return text == null ? "" : text.toLowerCase(Locale.ROOT).trim();
    }
}
