package com.interview.assistant.config;

import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.chat.StreamingChatLanguageModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import java.time.Duration;

/**
 * OpenAI-compatible chat model configuration.
 * Defaults to DeepSeek, while keeping Zhipu settings as a compatibility fallback.
 */
@Configuration
public class LlmConfig {

    private static final String DEEPSEEK_BASE_URL = "https://api.deepseek.com";
    private static final String DEEPSEEK_DEFAULT_MODEL = "deepseek-v4-flash";
    private static final String ZHIPU_BASE_URL = "https://open.bigmodel.cn/api/paas/v4";

    @Value("${llm.api-key:}")
    private String llmApiKey;

    @Value("${llm.base-url:}")
    private String llmBaseUrl;

    @Value("${llm.model:}")
    private String llmModel;

    @Value("${llm.question-model:}")
    private String llmQuestionModel;

    @Value("${llm.chat-model:}")
    private String llmChatModel;

    @Value("${llm.replay-model:}")
    private String llmReplayModel;

    @Value("${zhipu.apiKey:}")
    private String zhipuApiKey;

    @Value("${zhipu.model:glm-4-flash}")
    private String zhipuModel;

    @Value("${zhipu.questionModel:}")
    private String zhipuQuestionModel;

    @Value("${zhipu.chatModel:glm-4-flash}")
    private String zhipuChatModel;

    @Value("${zhipu.replayModel:glm-4-flash}")
    private String zhipuReplayModel;

    @Bean
    @Primary
    public ChatLanguageModel chatLanguageModel() {
        if (!isConfigured()) return messages -> { throw missingKey(); };
        return OpenAiChatModel.builder()
                .baseUrl(baseUrl())
                .apiKey(apiKey())
                .modelName(primaryModel())
                .temperature(0.7)
                .maxTokens(2048)
                .timeout(Duration.ofMinutes(2))
                .build();
    }

    /** 深挖问题生成专用：可用更快的 flash 模型提速（questionModel 未配置则返回主模型） */
    @Bean("questionChatModel")
    public ChatLanguageModel questionChatModel(ChatLanguageModel chatLanguageModel) {
        String qModel = questionModelName();
        if (!isConfigured() || qModel.equals(primaryModel())) {
            return chatLanguageModel;
        }
        return OpenAiChatModel.builder()
                .baseUrl(baseUrl())
                .apiKey(apiKey())
                .modelName(qModel)
                .temperature(0.7)
                .maxTokens(8192)
                .timeout(Duration.ofMinutes(2))
                .build();
    }

    @Bean("questionStreamingChatModel")
    public StreamingChatLanguageModel questionStreamingChatModel() {
        if (!isConfigured()) return (messages, handler) -> handler.onError(missingKey());
        return OpenAiStreamingChatModel.builder()
                .baseUrl(baseUrl())
                .apiKey(apiKey())
                .modelName(questionModelName())
                .temperature(0.7)
                .maxTokens(8192)
                .timeout(Duration.ofMinutes(2))
                .build();
    }

    /** 面试对话专用：快速模型 + 更高 maxTokens 避免截断 */
    @Bean("interviewChatModel")
    public ChatLanguageModel interviewChatModel() {
        if (!isConfigured()) return messages -> { throw missingKey(); };
        return OpenAiChatModel.builder()
                .baseUrl(baseUrl())
                .apiKey(apiKey())
                .modelName(chatModelName())
                .temperature(0.7)
                .maxTokens(4096)
                .timeout(Duration.ofMinutes(2))
                .build();
    }

    /** 面试复盘专用：纯文本分析，默认使用快速模型。 */
    @Bean("replayChatModel")
    public ChatLanguageModel replayChatModel() {
        if (!isConfigured()) return messages -> { throw missingKey(); };
        return OpenAiChatModel.builder()
                .baseUrl(baseUrl())
                .apiKey(apiKey())
                .modelName(replayModelName())
                .temperature(0.5)
                .maxTokens(8192)
                .timeout(Duration.ofMinutes(2))
                .build();
    }

    private String apiKey() {
        return firstNonBlank(llmApiKey, zhipuApiKey);
    }

    public boolean isConfigured() {
        return apiKey() != null;
    }

    private IllegalStateException missingKey() {
        return new IllegalStateException("AI 功能未配置。请设置 LLM_API_KEY 或 DEEPSEEK_API_KEY。");
    }

    private String baseUrl() {
        String explicit = firstNonBlank(llmBaseUrl);
        if (explicit != null) {
            return explicit;
        }
        return usingZhipuFallback() ? ZHIPU_BASE_URL : DEEPSEEK_BASE_URL;
    }

    private String primaryModel() {
        String fallback = usingZhipuFallback() ? zhipuModel : DEEPSEEK_DEFAULT_MODEL;
        return firstNonBlank(llmModel, fallback);
    }

    private String questionModelName() {
        return firstNonBlank(llmQuestionModel, llmModel,
                usingZhipuFallback() ? zhipuQuestionModel : null, primaryModel());
    }

    private String chatModelName() {
        return firstNonBlank(llmChatModel, llmModel,
                usingZhipuFallback() ? zhipuChatModel : null, primaryModel());
    }

    private String replayModelName() {
        return firstNonBlank(llmReplayModel, llmModel,
                usingZhipuFallback() ? zhipuReplayModel : null, primaryModel());
    }

    private boolean usingZhipuFallback() {
        return firstNonBlank(llmApiKey) == null && firstNonBlank(zhipuApiKey) != null;
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return null;
    }
}
