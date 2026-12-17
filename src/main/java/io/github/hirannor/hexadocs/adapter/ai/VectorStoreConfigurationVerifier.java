package io.github.hirannor.hexadocs.adapter.ai;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Fails the startup when the embedding and retrieval settings conflict with each other or with the
 * {@code vector_store} schema, instead of failing every ingestion job or question later with a database error.
 * <p>
 * It runs after all singletons exist, which includes the Liquibase migration, and before the message listeners start.
 * The rules are in {@link VectorStoreConfigurationCheck}; see {@code docs/CONFIGURATION.md}.
 */
@Component
class VectorStoreConfigurationVerifier implements SmartInitializingSingleton {

    private static final Logger LOGGER = LoggerFactory.getLogger(VectorStoreConfigurationVerifier.class);

    private static final String COLUMN_DIMENSIONS_SQL = """
            SELECT a.atttypmod
            FROM pg_attribute a
            WHERE a.attrelid = to_regclass('public.vector_store')
              AND a.attname = 'embedding'
              AND NOT a.attisdropped
            """;

    private static final String PG_SEARCH_SQL = "SELECT EXISTS (SELECT 1 FROM pg_extension WHERE extname = 'pg_search')";

    private static final String LEXICAL_COLUMN_SQL = """
            SELECT EXISTS (
                SELECT 1 FROM information_schema.columns
                WHERE table_schema = 'public'
                  AND table_name = 'vector_store'
                  AND column_name = 'lexical_content')
            """;

    private final JdbcClient jdbc;
    private final EmbeddingModel embeddingModel;
    private final SpringAiConfigurationProperties properties;
    private final Environment environment;
    private final String embeddingProvider;
    private final int configuredDimensions;

    VectorStoreConfigurationVerifier(
            final JdbcClient jdbc,
            final EmbeddingModel embeddingModel,
            final SpringAiConfigurationProperties properties,
            final Environment environment,
            @Value("${spring.ai.model.embedding}") final String embeddingProvider,
            @Value("${spring.ai.vectorstore.pgvector.dimensions}") final int configuredDimensions) {
        this.jdbc = jdbc;
        this.embeddingModel = embeddingModel;
        this.properties = properties;
        this.environment = environment;
        this.embeddingProvider = embeddingProvider;
        this.configuredDimensions = configuredDimensions;
    }

    /**
     * The embedding model the provider actually uses ({@code spring.ai.<provider>.embedding.model}).
     */
    static String effectiveEmbeddingModel(final Environment environment, final String embeddingProvider) {
        return environment.getProperty("spring.ai." + embeddingProvider + ".embedding.model", "unknown");
    }

    @Override
    public void afterSingletonsInstantiated() {
        final VectorStoreConfigurationCheck.Observation observation = observe();

        final List<String> warnings = VectorStoreConfigurationCheck.warnings(observation);
        warnings.forEach(warning -> LOGGER.warn("Vector store configuration | {}", warning));

        final List<String> conflicts = VectorStoreConfigurationCheck.conflicts(observation);

        if (!conflicts.isEmpty()) {
            throw new IllegalStateException("Conflicting embedding or retrieval settings:\n- "
                    + String.join("\n- ", conflicts));
        }

        LOGGER.info("Vector store configuration | embeddingProvider={} | embeddingModel={} | dimensions={} "
                        + "| hybridEnabled={}", observation.embeddingProvider(), observation.embeddingModel(),
                observation.configuredDimensions(), observation.hybridEnabled());
    }

    private VectorStoreConfigurationCheck.Observation observe() {
        final boolean hybridEnabled = properties.chat().retrieval().hybridEnabled();

        return new VectorStoreConfigurationCheck.Observation(
                embeddingProvider,
                effectiveEmbeddingModel(environment, embeddingProvider),
                configuredDimensions,
                modelDimensions(),
                columnDimensions(),
                hybridEnabled,
                exists(PG_SEARCH_SQL),
                exists(LEXICAL_COLUMN_SQL),
                properties.embedding().documentPrefix(),
                properties.embedding().queryPrefix());
    }

    private Integer columnDimensions() {
        return jdbc.sql(COLUMN_DIMENSIONS_SQL).query(Integer.class).optional().orElse(null);
    }

    private boolean exists(final String sql) {
        return Boolean.TRUE.equals(jdbc.sql(sql).query(Boolean.class).single());
    }

    /**
     * A known model answers from Spring AI's table; any other model costs one embedding call. An unreachable
     * provider must not stop the startup, so the comparison is skipped (with a warning) instead.
     */
    private Integer modelDimensions() {
        try {
            final int dimensions = embeddingModel.dimensions();
            return dimensions > 0 ? dimensions : null;
        } catch (final RuntimeException ex) {
            LOGGER.debug("Embedding dimensions could not be determined", ex);
            return null;
        }
    }
}
