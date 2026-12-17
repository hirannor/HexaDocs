package io.github.hirannor.hexadocs.adapter.ai.vectorstore;

import io.github.hirannor.hexadocs.adapter.ai.vectorstore.VectorStoreConfigurationCheck.Observation;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class VectorStoreConfigurationCheckTest {

    private static final String NOMIC_PREFIX = "search_document: ";
    private static final String NOMIC_QUERY_PREFIX = "search_query: ";

    @Test
    void defaultLocalSetupHasNoConflictsAndNoWarnings() {
        final Observation observation = ollama(768, 768, 768, true, true, true);

        assertThat(VectorStoreConfigurationCheck.conflicts(observation)).isEmpty();
        assertThat(VectorStoreConfigurationCheck.warnings(observation)).isEmpty();
    }

    @Test
    void openAiProviderSwitchedAloneConflictsWithTheDefaultDimensions() {
        final Observation observation = new Observation("openai", "text-embedding-3-small", 768, 1536, 768,
                true, true, true, NOMIC_PREFIX, NOMIC_QUERY_PREFIX);

        assertThat(VectorStoreConfigurationCheck.conflicts(observation))
                .singleElement()
                .satisfies(message -> assertThat(message)
                        .contains("text-embedding-3-small")
                        .contains("EMBEDDING_PROVIDER=openai")
                        .contains("1536")
                        .contains("EMBEDDING_DIMENSIONS=768"));
        assertThat(VectorStoreConfigurationCheck.warnings(observation))
                .anySatisfy(message -> assertThat(message).contains("EMBEDDING_DOCUMENT_PREFIX"));
    }

    @Test
    void openAiWithMatchingDimensionsAndEmptyPrefixesIsValid() {
        final Observation observation = new Observation("openai", "text-embedding-3-small", 1536, 1536, 1536,
                true, true, true, "", "");

        assertThat(VectorStoreConfigurationCheck.conflicts(observation)).isEmpty();
        assertThat(VectorStoreConfigurationCheck.warnings(observation)).isEmpty();
    }

    @Test
    void changedDimensionsOnAnExistingColumnConflict() {
        final Observation observation = ollama(1024, 1024, 768, true, true, true);

        assertThat(VectorStoreConfigurationCheck.conflicts(observation))
                .singleElement()
                .satisfies(message -> assertThat(message)
                        .contains("EMBEDDING_DIMENSIONS=1024")
                        .contains("768 dimensions")
                        .contains("re-index"));
    }

    @Test
    void modelAndColumnConflictsAreReportedTogether() {
        final Observation observation = ollama(768, 1024, 1536, true, true, true);

        assertThat(VectorStoreConfigurationCheck.conflicts(observation)).hasSize(2);
    }

    @Test
    void missingVectorColumnConflicts() {
        final Observation observation = new Observation("ollama", "nomic-embed-text", 768, 768, null,
                false, false, false, NOMIC_PREFIX, NOMIC_QUERY_PREFIX);

        assertThat(VectorStoreConfigurationCheck.conflicts(observation))
                .singleElement()
                .satisfies(message -> assertThat(message).contains("vector_store.embedding"));
    }

    @Test
    void hybridWithoutTheBm25SchemaConflicts() {
        final Observation observation = ollama(768, 768, 768, true, true, false);

        assertThat(VectorStoreConfigurationCheck.conflicts(observation))
                .singleElement()
                .satisfies(message -> assertThat(message)
                        .contains("RETRIEVAL_HYBRID_ENABLED=true")
                        .contains("HEXADOCS_LIQUIBASE_CONTEXTS"));
    }

    @Test
    void hybridWithoutParadeDbConflicts() {
        final Observation observation = ollama(768, 768, 768, true, false, false);

        assertThat(VectorStoreConfigurationCheck.conflicts(observation))
                .anySatisfy(message -> assertThat(message).contains("pg_search"));
    }

    @Test
    void vectorOnlyRetrievalNeedsNoBm25Schema() {
        final Observation observation = ollama(768, 768, 768, false, false, false);

        assertThat(VectorStoreConfigurationCheck.conflicts(observation)).isEmpty();
    }

    @Test
    void unknownModelDimensionsSkipTheModelComparisonWithAWarning() {
        final Observation observation = ollama(768, null, 768, true, true, true);

        assertThat(VectorStoreConfigurationCheck.conflicts(observation)).isEmpty();
        assertThat(VectorStoreConfigurationCheck.warnings(observation))
                .singleElement()
                .satisfies(message -> assertThat(message).contains("could not be determined"));
    }

    @Test
    void customDocumentPrefixWithHybridWarnsAboutTheLexicalIndex() {
        final Observation observation = new Observation("ollama", "nomic-embed-text", 768, 768, 768,
                true, true, true, "passage: ", NOMIC_QUERY_PREFIX);

        assertThat(VectorStoreConfigurationCheck.warnings(observation))
                .singleElement()
                .satisfies(message -> assertThat(message).contains("lexical_content"));
    }

    private static Observation ollama(final int configured, final Integer model, final Integer column,
                                      final boolean hybrid, final boolean pgSearch, final boolean lexicalColumn) {
        return new Observation("ollama", "nomic-embed-text", configured, model, column, hybrid, pgSearch,
                lexicalColumn, NOMIC_PREFIX, NOMIC_QUERY_PREFIX);
    }
}
