package com.interview.assistant.service;

import com.interview.assistant.model.SkillManifest;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkillRegistryServiceTest {

    @Test
    void shouldDiscoverAndValidateEveryBundledSkillManifest() {
        SkillRegistryService registry = new SkillRegistryService();
        List<SkillManifest> manifests = registry.list();

        assertEquals(7, manifests.size());
        assertEquals(7, manifests.stream().map(SkillManifest::getName).distinct().count());
        for (SkillManifest manifest : manifests) {
            assertFalse(manifest.getName().isBlank());
            assertFalse(manifest.getVersion().isBlank());
            assertFalse(manifest.getDescription().isBlank());
            assertFalse(manifest.getExamples().isEmpty());
            assertFalse(manifest.getTriggers().isEmpty());
            assertFalse(manifest.getToolScopes().isEmpty());
            assertFalse(manifest.getPermissions().isEmpty());
            assertFalse(manifest.getForbidden().isEmpty());
            assertFalse(manifest.getEvalCases().isEmpty());
        }
        assertEquals(List.of("algorithm"), registry.require("algorithm-practice-skill").getToolScopes());
        assertEquals(List.of("code"), registry.require("code-execution-skill").getToolScopes());
        assertTrue(registry.find("missing-skill").isEmpty());

        ToolRegistryService tools = new ToolRegistryService();
        for (SkillManifest manifest : manifests) {
            for (String scope : manifest.getToolScopes()) {
                assertTrue(tools.canUseScope(scope, manifest.getPermissions()),
                        "技能未授予工具范围所需权限: " + manifest.getName() + " / " + scope);
            }
        }
    }

    @Test
    void shouldRejectManifestWhoseNameDoesNotMatchDirectory() {
        SkillManifest manifest = completeManifest("wrong-name");

        assertThrows(IllegalStateException.class,
                () -> SkillRegistryService.validateManifest(manifest, "expected-name"));
    }

    private SkillManifest completeManifest(String name) {
        SkillManifest manifest = new SkillManifest();
        manifest.setName(name);
        manifest.setVersion("1.0.0");
        manifest.setDescription("test manifest");
        manifest.setExamples(List.of("example"));
        manifest.setTriggers(List.of("触发词"));
        manifest.setToolScopes(List.of("interview"));
        manifest.setPermissions(List.of("interview.read"));
        manifest.setForbidden(List.of("fabrication"));
        manifest.setEvalCases(List.of("case-1"));
        return manifest;
    }
}
