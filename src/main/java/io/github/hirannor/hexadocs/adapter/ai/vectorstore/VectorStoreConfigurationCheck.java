package io.github.hirannor.hexadocs.adapter.ai.vectorstore;

import java.util.ArrayList;
import java.util.List;

/**
 * Decides whether the embedding and retrieval settings fit each other and the {@code vector_store} schema.
 * <p>
 * Pure logic over the observed values, so every conflict is unit-testable without a database or an embedding model.
 * {@link VectorStoreConfigurationVerifier} collects the values at startup. The valid combinations and the error
 * messages are documented in {@code docs/CONFIGURATION.md}.
 */
final class VectorStoreConfigurationCheck {

    static final String DEFAULT_DOCUMENT_PREFIX = "search_document: ";

    private VectorStoreConfigurationCheck() {
    }

    /**
     * The observed configuration and schema values.
     *
     * @param embeddingProvider    {@code EMBEDDING_PROVIDER}
     * @param embeddingModel       the embedding model actually used by the provider
     * @param configuredDimensions {@code EMBEDDING_DIMENSIONS}
     * @param modelDimensions      the vector size the embedding model produces, or {@code null} when unknown
     * @param columnDimensions     the size of the {@code vector_store.embedding} column, or {@code null} when missing
     * @param hybridEnabled        {@code RETRIEVAL_HYBRID_ENABLED}
     * @param pgSearchInstalled    whether the {@code pg_search} extension is installed
     * @param lexicalColumnPresent whether {@code vector_store.lexical_content} exists
     * @param documentPrefix       {@code EMBEDDING_DOCUMENT_PREFIX}
     * @param queryPrefix          {@code EMBEDDING_QUERY_PREFIX}
     */
    record Observation(
            String embeddingProvider,
            String embeddingModel,
            int configuredDimensions,
            Integer modelDimensions,
            Integer columnDimensions,
            boolean hybridEnabled,
            boolean pgSearchInstalled,
            boolean lexicalColumnPresent,
            String documentPrefix,
            String queryPrefix
    ) {
    }

    /**
     * @return one message per conflict, each naming the settings involved and how to fix them; empty when valid
     */
    static List<String> conflicts(final Observation observation) {
        final List<String> conflicts = new ArrayList<>();

        if (observation.columnDimensions() == null) {
            conflicts.add("The vector_store.embedding column does not exist. The Liquibase changesets of the vector "
                    + "store (006) have not run against this database.");
        } else if (observation.columnDimensions() != observation.configuredDimensions()) {
            conflicts.add(("EMBEDDING_DIMENSIONS=%d does not match the vector_store.embedding column, which has %d "
                    + "dimensions (it was created with the value configured on the first start). Set "
                    + "EMBEDDING_DIMENSIONS=%d, or re-create the vector_store table for the new size and re-index "
                    + "the documents.").formatted(observation.configuredDimensions(),
                    observation.columnDimensions(), observation.columnDimensions()));
        }

        if (observation.modelDimensions() != null
                && observation.modelDimensions() != observation.configuredDimensions()) {
            conflicts.add(("The embedding model '%s' (EMBEDDING_PROVIDER=%s, EMBEDDING_MODEL) produces vectors with "
                    + "%d dimensions, but EMBEDDING_DIMENSIONS=%d. Set EMBEDDING_DIMENSIONS=%d together with a "
                    + "matching vector_store column, or choose an embedding model with %d dimensions.")
                    .formatted(observation.embeddingModel(), observation.embeddingProvider(),
                            observation.modelDimensions(), observation.configuredDimensions(),
                            observation.modelDimensions(), observation.configuredDimensions()));
        }

        if (observation.hybridEnabled() && !observation.pgSearchInstalled()) {
            conflicts.add("RETRIEVAL_HYBRID_ENABLED=true needs ParadeDB with the pg_search extension, which is not "
                    + "installed in this database. Use the paradedb image (docker-compose.yaml), or set "
                    + "RETRIEVAL_HYBRID_ENABLED=false and HEXADOCS_LIQUIBASE_CONTEXTS=vector.");
        }

        if (observation.hybridEnabled() && !observation.lexicalColumnPresent()) {
            conflicts.add("RETRIEVAL_HYBRID_ENABLED=true needs the BM25 schema (vector_store.lexical_content), which "
                    + "the Liquibase context 'hybrid' creates. Include it in HEXADOCS_LIQUIBASE_CONTEXTS "
                    + "(vector,hybrid), or set RETRIEVAL_HYBRID_ENABLED=false.");
        }

        return List.copyOf(conflicts);
    }

    /**
     * @return one message per suspicious but working combination; empty when there is nothing to note
     */
    static List<String> warnings(final Observation observation) {
        final List<String> warnings = new ArrayList<>();

        if ("openai".equals(observation.embeddingProvider())
                && (!observation.documentPrefix().isBlank() || !observation.queryPrefix().isBlank())) {
            warnings.add("EMBEDDING_DOCUMENT_PREFIX and EMBEDDING_QUERY_PREFIX default to the nomic-embed-text "
                    + "prefixes. OpenAI embedding models do not use them. Set both to an empty value.");
        }

        if (observation.hybridEnabled() && !observation.documentPrefix().isBlank()
                && !DEFAULT_DOCUMENT_PREFIX.equals(observation.documentPrefix())) {
            warnings.add("EMBEDDING_DOCUMENT_PREFIX is not '" + DEFAULT_DOCUMENT_PREFIX + "': the BM25 column "
                    + "lexical_content strips only that literal prefix, so your prefix is part of the lexical index.");
        }

        if (observation.modelDimensions() == null) {
            warnings.add("The vector size of the embedding model could not be determined, so it was not compared "
                    + "with EMBEDDING_DIMENSIONS. The embedding provider is probably unreachable.");
        }

        return List.copyOf(warnings);
    }
}
