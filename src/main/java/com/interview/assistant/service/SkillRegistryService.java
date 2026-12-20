package com.interview.assistant.service;

import com.interview.assistant.model.SkillManifest;
import jakarta.annotation.PostConstruct;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Service;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.Constructor;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class SkillRegistryService {

    private static final String MANIFEST_PATTERN = "classpath*:skill-packs/*/manifest.yml";
    private static final Pattern SKILL_DIRECTORY_PATTERN = Pattern.compile("skill-packs/([^/]+)/manifest\\.yml$");

    private final PathMatchingResourcePatternResolver resourceResolver = new PathMatchingResourcePatternResolver();
    private final Yaml yaml = new Yaml(new Constructor(SkillManifest.class, new LoaderOptions()));
    private volatile Map<String, SkillManifest> manifests;

    @PostConstruct
    void initialize() {
        manifests();
    }

    public List<SkillManifest> list() {
        return List.copyOf(manifests().values());
    }

    public Optional<SkillManifest> find(String name) {
        return Optional.ofNullable(manifests().get(name));
    }

    public SkillManifest require(String name) {
        return find(name).orElseThrow(() -> new IllegalArgumentException("未注册的 skill: " + name));
    }

    private Map<String, SkillManifest> manifests() {
        Map<String, SkillManifest> current = manifests;
        if (current != null) {
            return current;
        }
        synchronized (this) {
            if (manifests == null) {
                manifests = loadManifests();
            }
            return manifests;
        }
    }

    private Map<String, SkillManifest> loadManifests() {
        try {
            List<Resource> resources = new ArrayList<>(List.of(resourceResolver.getResources(MANIFEST_PATTERN)));
            resources.sort(Comparator.comparing(Resource::getDescription));
            if (resources.isEmpty()) {
                throw new IllegalStateException("未发现 skill manifest: " + MANIFEST_PATTERN);
            }
            Map<String, SkillManifest> loaded = new LinkedHashMap<>();
            for (Resource resource : resources) {
                SkillManifest manifest;
                try (InputStream input = resource.getInputStream()) {
                    manifest = yaml.loadAs(input, SkillManifest.class);
                }
                String directoryName = skillDirectoryName(resource);
                validateManifest(manifest, directoryName);
                if (loaded.putIfAbsent(manifest.getName(), manifest) != null) {
                    throw new IllegalStateException("重复的 skill manifest: " + manifest.getName());
                }
            }
            return Collections.unmodifiableMap(new LinkedHashMap<>(loaded));
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("加载 skill registry 失败", e);
        }
    }

    private String skillDirectoryName(Resource resource) throws Exception {
        Matcher matcher = SKILL_DIRECTORY_PATTERN.matcher(resource.getURL().toString());
        if (!matcher.find()) {
            throw new IllegalStateException("无法识别 skill manifest 目录: " + resource.getDescription());
        }
        return matcher.group(1);
    }

    static void validateManifest(SkillManifest manifest, String directoryName) {
        if (manifest == null) {
            throw new IllegalStateException("空 skill manifest: " + directoryName);
        }
        requireText(manifest.getName(), "name", directoryName);
        requireText(manifest.getVersion(), "version", directoryName);
        requireText(manifest.getDescription(), "description", directoryName);
        if (!manifest.getName().equals(directoryName)) {
            throw new IllegalStateException("skill manifest name 与目录不一致: " + directoryName + " != " + manifest.getName());
        }
        requireList(manifest.getExamples(), "examples", directoryName);
        requireList(manifest.getTriggers(), "triggers", directoryName);
        requireList(manifest.getToolScopes(), "toolScopes", directoryName);
        requireList(manifest.getPermissions(), "permissions", directoryName);
        requireList(manifest.getForbidden(), "forbidden", directoryName);
        requireList(manifest.getEvalCases(), "evalCases", directoryName);
    }

    private static void requireText(String value, String field, String directoryName) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("skill manifest 缺少 " + field + ": " + directoryName);
        }
    }

    private static void requireList(List<String> values, String field, String directoryName) {
        if (values == null || values.isEmpty() || values.stream().anyMatch(value -> value == null || value.isBlank())) {
            throw new IllegalStateException("skill manifest 缺少有效 " + field + ": " + directoryName);
        }
    }
}
