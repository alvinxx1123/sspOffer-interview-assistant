package com.interview.assistant;

import com.interview.assistant.config.LlmConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertFalse;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:startup;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "llm.api-key=",
        "zhipu.apiKey="
})
@ActiveProfiles("test")
class ApplicationStartupTest {

    @Autowired
    private LlmConfig llmConfig;

    @Test
    void contextStartsWithoutModelKey() {
        assertFalse(llmConfig.isConfigured());
    }
}
