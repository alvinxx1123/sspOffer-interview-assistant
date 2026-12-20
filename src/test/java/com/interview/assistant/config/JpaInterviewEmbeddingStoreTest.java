package com.interview.assistant.config;

import com.interview.assistant.entity.InterviewEmbeddingEntry;
import com.interview.assistant.repository.InterviewEmbeddingEntryStore;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class JpaInterviewEmbeddingStoreTest {

    @Test
    void shouldPersistSearchAndRemoveSegments() {
        FakeEmbeddingEntryStore entries = new FakeEmbeddingEntryStore();
        JpaInterviewEmbeddingStore store = new JpaInterviewEmbeddingStore(entries);
        TextSegment segment = TextSegment.from("Redis 缓存一致性", Metadata.from(Map.of(
                "experienceId", "101",
                "company", "字节跳动",
                "department", "基础架构",
                "source", "牛客",
                "citationId", "rag-test-citation",
                "type", "八股_Java"
        )));

        store.add(new Embedding(new float[]{1f, 0f, 0f}), segment);

        JpaInterviewEmbeddingStore reloaded = new JpaInterviewEmbeddingStore(entries);
        assertEquals(1, reloaded.segmentCount());
        var matches = reloaded.findRelevant(new Embedding(new float[]{1f, 0f, 0f}), 3, 0.9);
        assertEquals(1, matches.size());
        assertEquals("Redis 缓存一致性", matches.get(0).embedded().text());
        assertEquals("牛客", matches.get(0).embedded().metadata().getString("source"));
        assertEquals("rag-test-citation", matches.get(0).embedded().metadata().getString("citationId"));

        reloaded.removeByExperienceId(101L);
        assertEquals(0, reloaded.segmentCount());
    }

    private static class FakeEmbeddingEntryStore implements InterviewEmbeddingEntryStore {
        private final Map<String, InterviewEmbeddingEntry> entries = new LinkedHashMap<>();

        @Override
        public InterviewEmbeddingEntry save(InterviewEmbeddingEntry entry) {
            entries.put(entry.getStoreId(), entry);
            return entry;
        }

        @Override
        public List<InterviewEmbeddingEntry> findAll() {
            return new ArrayList<>(entries.values());
        }

        @Override
        public Optional<InterviewEmbeddingEntry> findByStoreId(String storeId) {
            return Optional.ofNullable(entries.get(storeId));
        }

        @Override
        public List<InterviewEmbeddingEntry> findByExperienceId(String experienceId) {
            return entries.values().stream()
                    .filter(e -> Objects.equals(experienceId, e.getExperienceId()))
                    .toList();
        }

        @Override
        public void delete(InterviewEmbeddingEntry entry) {
            entries.remove(entry.getStoreId());
        }

        @Override
        public void deleteAll() {
            entries.clear();
        }

        @Override
        public void deleteAll(Iterable<? extends InterviewEmbeddingEntry> toDelete) {
            for (InterviewEmbeddingEntry entry : toDelete) {
                delete(entry);
            }
        }
    }
}
