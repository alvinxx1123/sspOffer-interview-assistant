package com.interview.assistant.config;

import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.embedding.onnx.allminilml6v2.AllMiniLmL6V2EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingStore;
import com.interview.assistant.repository.InterviewEmbeddingEntryRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

import java.io.IOException;

@Configuration
public class AppConfig implements WebMvcConfigurer {

    /** 生产部署：前端打包后放入 static，SPA 路由回退到 index.html */
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/**")
                .addResourceLocations("classpath:/static/")
                .resourceChain(true)
                .addResolver(new PathResourceResolver() {
                    @Override
                    protected Resource getResource(String resourcePath, Resource location) throws IOException {
                        if (resourcePath.startsWith("api")) return null;
                        Resource r = location.createRelative(resourcePath);
                        if (r.exists() && r.isReadable()) return r;
                        return new ClassPathResource("/static/index.html");
                    }
                });
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOriginPatterns("*")
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*");
    }

    /** 智谱 Embedding 单独配置；未配置时使用本地 AllMiniLM，避免 DeepSeek key 被误发到智谱接口。 */
    @Bean
    public EmbeddingModel embeddingModel(@Value("${zhipu.apiKey:}") String zhipuApiKey,
                                        @Value("${zhipu.embedding.base-url:}") String zhipuEmbeddingBaseUrl,
                                        @Value("${zhipu.embedding.model:embedding-2}") String zhipuEmbeddingModel,
                                        WebClient.Builder webClientBuilder) {
        String key = firstNonBlank(zhipuApiKey);
        if (key != null && !key.isBlank()) {
            return new ZhipuEmbeddingModel(key, zhipuEmbeddingBaseUrl, zhipuEmbeddingModel, webClientBuilder);
        }
        return new AllMiniLmL6V2EmbeddingModel();
    }

    @Bean
    public EmbeddingStore<TextSegment> embeddingStore(InterviewEmbeddingEntryRepository repository) {
        return new JpaInterviewEmbeddingStore(repository);
    }

    @Bean
    public WebClient.Builder webClientBuilder() {
        return WebClient.builder();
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
