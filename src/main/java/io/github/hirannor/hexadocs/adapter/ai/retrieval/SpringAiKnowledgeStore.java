package io.github.hirannor.hexadocs.adapter.ai.retrieval;

import io.github.hirannor.hexadocs.adapter.ai.SpringAiConfigurationProperties;
import io.github.hirannor.hexadocs.application.document.port.storage.knowledge.KnowledgeStore;
import io.github.hirannor.hexadocs.application.document.port.storage.knowledge.VectorDocument;
import io.github.hirannor.hexadocs.application.document.port.storage.knowledge.VectorQuery;
import io.github.hirannor.hexadocs.application.document.port.storage.knowledge.VectorSearchResult;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Component
class SpringAiKnowledgeStore implements KnowledgeStore {

    private static final Logger LOGGER = LoggerFactory.getLogger(SpringAiKnowledgeStore.class);

    private static final String KNOWLEDGE_BASE_ID_METADATA_KEY = "knowledgeBaseId";

    private static final String DOCUMENT_ID_METADATA_KEY = "documentId";

    private static final String REMOVE_OBSOLETE_SQL = """
            DELETE FROM vector_store
            WHERE metadata ->> ? = ?
              AND NOT (id = ANY (?))
            """;

    private final VectorStore store;
    private final JdbcTemplate jdbcTemplate;
    private final Bm25Search bm25Search;
    private final ReciprocalRankFusion rankFusion;
    private final SpringAiConfigurationProperties.RetrievalProperties retrievalProperties;
    private final SpringAiConfigurationProperties.EmbeddingProperties embeddingProperties;

    SpringAiKnowledgeStore(final VectorStore store, final JdbcTemplate jdbcTemplate, final Bm25Search bm25Search,
                           final ReciprocalRankFusion rankFusion, final SpringAiConfigurationProperties properties) {
        this.store = store;
        this.jdbcTemplate = jdbcTemplate;
        this.bm25Search = bm25Search;
        this.rankFusion = rankFusion;
        this.retrievalProperties = properties.chat().retrieval();
        this.embeddingProperties = properties.embedding();
    }

    @Override
    public void store(final List<VectorDocument> documents) {
        if (documents.isEmpty()) {
            return;
        }

        final List<Document> springDocuments = documents.stream()
                .map(this::toSpringDocument)
                .toList();

        LOGGER.debug("Storing {} vector documents", springDocuments.size());

        store.add(springDocuments);
    }

    @Override
    public void removeObsolete(final DocumentId documentId, final Set<String> currentIds) {
        final Object[] keep = currentIds.stream().map(UUID::fromString).toArray();

        final int removed = jdbcTemplate.update(REMOVE_OBSOLETE_SQL, statement -> {
            statement.setString(1, DOCUMENT_ID_METADATA_KEY);
            statement.setString(2, documentId.asText());
            statement.setArray(3, statement.getConnection().createArrayOf("uuid", keep));
        });

        LOGGER.info("Obsolete vectors removed | documentId={} | kept={} | removed={}", documentId.asText(),
                currentIds.size(), removed);
    }

    @Override
    public List<VectorSearchResult> search(final VectorQuery query) {
        final long startedAt = System.nanoTime();

        final List<VectorSearchResult> results = retrievalProperties.hybridEnabled()
                ? hybridSearch(query)
                : vectorOnlySearch(query);

        LOGGER.debug("Retrieval completed: strategy={}, results={}, duration={} ms",
                retrievalProperties.hybridEnabled() ? "hybrid" : "vector",
                results.size(),
                (System.nanoTime() - startedAt) / 1_000_000);

        return results;
    }

    private List<VectorSearchResult> vectorOnlySearch(final VectorQuery query) {
        return vectorSearch(query, retrievalProperties.topK()).stream()
                .map(candidate -> new VectorSearchResult(candidate.id(), candidate.content(), candidate.score(), candidate.metadata()))
                .toList();
    }

    private List<VectorSearchResult> hybridSearch(final VectorQuery query) {
        final int candidateTopK = retrievalProperties.candidateTopK();

        final List<RankedCandidate> vectorCandidates = vectorSearch(query, candidateTopK);
        final List<RankedCandidate> bm25Candidates = bm25Search.search(query.text(), query.knowledgeBaseId().asText(), candidateTopK);

        final List<FusedSearchResult> fusedResults = rankFusion.fuse(vectorCandidates, bm25Candidates, retrievalProperties.topK(), retrievalProperties.rrfRankConstant());

        LOGGER.debug("Hybrid search: vectorCandidates={}, bm25Candidates={}, fusedResults={}", vectorCandidates.size(), bm25Candidates.size(), fusedResults.size());

        fusedResults.forEach(result -> LOGGER.debug("Ranked chunk: id={}, vectorScore={}, bm25Score={}, fusionScore={}", result.id(), result.vectorScore(), result.bm25Score(), result.fusionScore()));

        return fusedResults.stream()
                .map(this::toHybridSearchResult)
                .toList();
    }

    private List<RankedCandidate> vectorSearch(final VectorQuery query, final int topK) {
        final long startedAt = System.nanoTime();

        final String prefixedQuery = embeddingProperties.queryPrefix() + query.text();

        final SearchRequest request = SearchRequest.builder()
                .query(prefixedQuery)
                .topK(topK)
                .similarityThreshold(retrievalProperties.similarityThreshold())
                .filterExpression(buildKnowledgeBaseFilter(query))
                .build();

        final List<Document> documents = store.similaritySearch(request);

        if (documents == null || documents.isEmpty()) {
            return List.of();
        }

        final List<RankedCandidate> candidates = documents.stream()
                .map(this::toRankedCandidate)
                .toList();

        LOGGER.debug("Vector search returned {} candidates in {} ms", candidates.size(), (System.nanoTime() - startedAt) / 1_000_000);

        return candidates;
    }

    private Document toSpringDocument(final VectorDocument vectorDocument) {
        final Map<String, Object> metadata = new HashMap<>(vectorDocument.metadata());

        metadata.put(KNOWLEDGE_BASE_ID_METADATA_KEY, vectorDocument.knowledgeBaseId().asText());

        final String prefixedContent = embeddingProperties.documentPrefix() + vectorDocument.content();

        return new Document(vectorDocument.id(), prefixedContent, metadata);
    }

    private RankedCandidate toRankedCandidate(final Document document) {
        return new RankedCandidate(document.getId(), document.getText(), document.getMetadata(), extractScore(document));
    }

    private VectorSearchResult toHybridSearchResult(final FusedSearchResult result) {
        final Map<String, Object> metadata = new HashMap<>(result.metadata());

        metadata.put("retrievalStrategy", "hybrid");
        metadata.put("fusionScore", result.fusionScore());

        if (result.vectorScore() != null) {
            metadata.put("vectorScore", result.vectorScore());
        }

        if (result.bm25Score() != null) {
            metadata.put("bm25Score", result.bm25Score());
        }

        return new VectorSearchResult(result.id(), result.content(), result.fusionScore(), metadata);
    }

    private String buildKnowledgeBaseFilter(final VectorQuery query) {
        return buildKnowledgeBaseFilter(query.knowledgeBaseId());
    }

    private String buildKnowledgeBaseFilter(final KnowledgeBaseId knowledgeBaseId) {
        return "%s == '%s'".formatted(KNOWLEDGE_BASE_ID_METADATA_KEY, knowledgeBaseId.asText());
    }

    private double extractScore(final Document document) {
        return document.getScore() == null ? 0.0 : document.getScore();
    }
}
