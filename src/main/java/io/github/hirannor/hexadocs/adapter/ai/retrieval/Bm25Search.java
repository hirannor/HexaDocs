package io.github.hirannor.hexadocs.adapter.ai.retrieval;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;

@Component
class Bm25Search {

    private static final Logger LOGGER = LoggerFactory.getLogger(Bm25Search.class);

    private static final TypeReference<Map<String, Object>> METADATA_TYPE = new TypeReference<>() {};

    private static final String SEARCH_SQL = """
            SELECT id,
                   content,
                   metadata,
                   pdb.score(id) AS score
            FROM public.vector_store
            WHERE lexical_content ||| CAST(:query AS text)
              AND metadata ->> 'knowledgeBaseId' = :knowledgeBaseId
            ORDER BY score DESC, id ASC
            LIMIT :topK
            """;

    private final JdbcClient jdbc;
    private final ObjectMapper objectMapper;

    Bm25Search(final JdbcClient jdbc, final ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    List<RankedCandidate> search(final String query, final String knowledgeBaseId, final int topK) {
        if (query == null || query.isBlank()) {
            return List.of();
        }

        final long startedAt = System.nanoTime();

        final List<RankedCandidate> results = jdbc.sql(SEARCH_SQL)
                .param("query", query)
                .param("knowledgeBaseId", knowledgeBaseId)
                .param("topK", topK)
                .query((rs, rowNum) -> new RankedCandidate(
                        rs.getString("id"),
                        rs.getString("content"),
                        deserializeMetadata(rs.getString("metadata")),
                        rs.getDouble("score")))
                .list();

        LOGGER.debug("BM25 search returned {} candidates in {} ms", results.size(), (System.nanoTime() - startedAt) / 1_000_000);

        return results;
    }

    private Map<String, Object> deserializeMetadata(final String metadata) {
        if (metadata == null || metadata.isBlank()) {
            return Map.of();
        }

        return objectMapper.readValue(metadata, METADATA_TYPE);
    }
}