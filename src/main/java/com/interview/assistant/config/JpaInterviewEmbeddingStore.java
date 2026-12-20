package com.interview.assistant.config;

import com.interview.assistant.entity.InterviewEmbeddingEntry;
import com.interview.assistant.repository.InterviewEmbeddingEntryStore;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import dev.langchain4j.store.embedding.EmbeddingStore;

import java.util.*;
import java.util.stream.Collectors;

public class JpaInterviewEmbeddingStore implements EmbeddingStore<TextSegment>, InterviewSegmentStore {

    private final InterviewEmbeddingEntryStore repository;

    public JpaInterviewEmbeddingStore(InterviewEmbeddingEntryStore repository) {
        this.repository = repository;
    }

    @Override
    public String add(Embedding embedding) {
        String id = UUID.randomUUID().toString();
        saveEntry(id, embedding, null);
        return id;
    }

    @Override
    public String add(Embedding embedding, TextSegment segment) {
        String id = UUID.randomUUID().toString();
        saveEntry(id, embedding, segment);
        return id;
    }

    @Override
    public void add(String id, Embedding embedding) {
        saveEntry(id, embedding, null);
    }

    @Override
    public List<String> addAll(List<Embedding> embeddings) {
        List<String> ids = new ArrayList<>(embeddings.size());
        for (Embedding embedding : embeddings) {
            ids.add(add(embedding));
        }
        return ids;
    }

    @Override
    public List<String> addAll(List<Embedding> embeddings, List<TextSegment> segments) {
        if (embeddings.size() != segments.size()) {
            throw new IllegalArgumentException("embeddings and segments size must match");
        }
        List<String> ids = new ArrayList<>(embeddings.size());
        for (int i = 0; i < embeddings.size(); i++) {
            ids.add(add(embeddings.get(i), segments.get(i)));
        }
        return ids;
    }

    @Override
    public void remove(String id) {
        repository.findByStoreId(id).ifPresent(repository::delete);
    }

    @Override
    public void removeByExperienceId(Long experienceId) {
        if (experienceId == null) return;
        repository.deleteAll(repository.findByExperienceId(experienceId.toString()));
    }

    @Override
    public void clear() {
        repository.deleteAll();
    }

    @Override
    public List<TextSegment> allSegments() {
        return repository.findAll().stream()
                .map(this::toSegment)
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
    }

    @Override
    public long segmentCount() {
        return allSegments().size();
    }

    @Override
    public List<EmbeddingMatch<TextSegment>> findRelevant(Embedding referenceEmbedding, int maxResults, double minScore) {
        float[] ref = referenceEmbedding.vector();
        return repository.findAll().stream()
                .map(entry -> {
                    float[] vector = parseVector(entry.getVectorText());
                    double score = cosineScore(ref, vector);
                    return new EmbeddingMatch<>(score, entry.getStoreId(), new Embedding(vector), toSegment(entry));
                })
                .filter(match -> match.score() >= minScore)
                .sorted((a, b) -> Double.compare(b.score(), a.score()))
                .limit(maxResults)
                .collect(Collectors.toList());
    }

    private void saveEntry(String id, Embedding embedding, TextSegment segment) {
        if (id == null || id.isBlank()) {
            id = UUID.randomUUID().toString();
        }
        repository.findByStoreId(id).ifPresent(repository::delete);
        InterviewEmbeddingEntry entry = new InterviewEmbeddingEntry();
        entry.setStoreId(id);
        entry.setVectorText(serializeVector(embedding.vector()));
        if (segment != null) {
            entry.setSegmentText(segment.text());
            if (segment.metadata() != null) {
                entry.setExperienceId(meta(segment, "experienceId"));
                entry.setCompany(meta(segment, "company"));
                entry.setDepartment(meta(segment, "department"));
                entry.setPosition(meta(segment, "position"));
                entry.setSource(meta(segment, "source"));
                entry.setCitationId(meta(segment, "citationId"));
                entry.setType(meta(segment, "type"));
            }
        }
        repository.save(entry);
    }

    private TextSegment toSegment(InterviewEmbeddingEntry entry) {
        if (entry.getSegmentText() == null) return null;
        Map<String, String> meta = new LinkedHashMap<>();
        put(meta, "experienceId", entry.getExperienceId());
        put(meta, "company", entry.getCompany());
        put(meta, "department", entry.getDepartment());
        put(meta, "position", entry.getPosition());
        put(meta, "source", entry.getSource());
        put(meta, "citationId", entry.getCitationId());
        put(meta, "type", entry.getType());
        return TextSegment.from(entry.getSegmentText(), Metadata.from(meta));
    }

    private static void put(Map<String, String> map, String key, String value) {
        if (value != null) map.put(key, value);
    }

    private static String meta(TextSegment segment, String key) {
        Object value = segment.metadata().get(key);
        return value != null ? value.toString() : null;
    }

    private static String serializeVector(float[] vector) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(vector[i]);
        }
        return sb.toString();
    }

    private static float[] parseVector(String text) {
        if (text == null || text.isBlank()) return new float[0];
        String[] parts = text.split(",");
        float[] vector = new float[parts.length];
        for (int i = 0; i < parts.length; i++) {
            vector[i] = Float.parseFloat(parts[i]);
        }
        return vector;
    }

    private static double cosineScore(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length) return 0;
        double dot = 0, na = 0, nb = 0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            na += a[i] * a[i];
            nb += b[i] * b[i];
        }
        if (na == 0 || nb == 0) return 0;
        return dot / (Math.sqrt(na) * Math.sqrt(nb));
    }
}
