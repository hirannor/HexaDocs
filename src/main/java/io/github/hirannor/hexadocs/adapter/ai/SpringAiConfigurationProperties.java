package io.github.hirannor.hexadocs.adapter.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("adapter.ai")
public record SpringAiConfigurationProperties(
        String provider,
        ChatProperties chat,
        EmbeddingProperties embedding,
        QueryRewriterProperties queryRewriter
) {

    public record ChatProperties(
            String model,
            double temperature,
            int maxTokens,
            RetrievalProperties retrieval
    ) {
    }

    public record RetrievalProperties(
            int topK,
            double similarityThreshold,
            boolean hybridEnabled,
            int candidateTopK,
            int rrfRankConstant
    ) {

        public RetrievalProperties {
            if (topK <= 0) {
                throw new IllegalArgumentException("Top K must be positive");
            }

            if (!Double.isFinite(similarityThreshold) || similarityThreshold < 0.0 || similarityThreshold > 1.0) {
                throw new IllegalArgumentException("Similarity threshold must be between 0 and 1");
            }

            if (candidateTopK < topK) {
                throw new IllegalArgumentException("Candidate Top K must be greater than or equal to Top K");
            }

            if (rrfRankConstant <= 0) {
                throw new IllegalArgumentException("RRF rank constant must be positive");
            }
        }
    }

    public record EmbeddingProperties(
            String model,
            String documentPrefix,
            String queryPrefix
    ) {
    }

    public record QueryRewriterProperties(
            String model,
            double temperature,
            int maxTokens,
            int maxQueryLength,
            int maxAdditionalCharacters
    ) {
    }
}