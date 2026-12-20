package com.interview.assistant;

import com.interview.assistant.service.ExternalMcpClientService;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:mcpsdk;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "llm.api-key=",
        "zhipu.apiKey=",
        "app.mcp.api-token=secret",
        "app.mcp.approval-token=approve"
})
@ActiveProfiles("test")
class McpSdkCompatibilityTest {

    @LocalServerPort
    private int port;

    @Test
    void externalClientServiceShouldUseOfficialSdkAndListTools() {
        ExternalMcpClientService service = new ExternalMcpClientService(
                true, "http://127.0.0.1:" + port, "/api/mcp", "secret", 10);

        var tools = service.listTools();

        assertEquals(6, tools.size());
        assertTrue(tools.stream().anyMatch(tool -> "sspoffer_interview_search".equals(tool.name())));
    }

    @Test
    void officialSdkClientShouldInitializeAndListTools() {
        HttpClientStreamableHttpTransport transport = HttpClientStreamableHttpTransport
                .builder("http://127.0.0.1:" + port)
                .endpoint("/api/mcp")
                .connectTimeout(Duration.ofSeconds(10))
                .httpRequestCustomizer((builder, method, uri, body, context) ->
                        builder.header("Authorization", "Bearer secret"))
                .build();

        try (McpSyncClient client = McpClient.sync(transport)
                .requestTimeout(Duration.ofSeconds(10))
                .build()) {
            var initialized = client.initialize();
            assertNotNull(initialized);
            assertEquals("2025-06-18", initialized.protocolVersion());

            var tools = client.listTools();
            assertNotNull(tools);
            assertEquals(6, tools.tools().size());
            assertTrue(tools.tools().stream().anyMatch(tool -> "sspoffer_code_run".equals(tool.name())));
        }
    }
}
