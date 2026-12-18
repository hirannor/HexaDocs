package io.github.hirannor.hexadocs.adapter.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("adapter.ai")
public record SpringAiConfigurationProperties(
        String provider,
        ChatProperties chat,
        EmbeddingProperties embedding,
        QueryRewriterProperties queryRewriter,
        DocumentClassifierProperties documentClassifier,
        ReceiptExtractorProperties receiptExtractor,
        ProductNormalizerProperties productNormalizer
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

    /**
     * Embedding prefixes. The model is chosen per provider ({@code spring.ai.<provider>.embedding.model}).
     */
    public record EmbeddingProperties(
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

    /**
     * Settings of the LLM document classifier.
     *
     * @param maxInputCharacters the number of leading characters of the extracted text sent to the model
     */
    public record DocumentClassifierProperties(
            String model,
            double temperature,
            int maxTokens,
            int maxInputCharacters
    ) {

        public DocumentClassifierProperties {
            if (model == null || model.isBlank()) {
                throw new IllegalArgumentException("Document classifier model must not be blank");
            }

            if (!Double.isFinite(temperature) || temperature < 0.0) {
                throw new IllegalArgumentException("Document classifier temperature must not be negative");
            }

            if (maxTokens <= 0) {
                throw new IllegalArgumentException("Document classifier max tokens must be positive");
            }

            if (maxInputCharacters <= 0) {
                throw new IllegalArgumentException("Document classifier max input characters must be positive");
            }
        }
    }

    /**
     * Settings of the LLM receipt extractor.
     *
     * @param maxInputCharacters the longest extracted receipt text sent to the model; a longer text fails the
     *                           extraction instead of being cut, so no printed line is silently lost
     */
    public record ReceiptExtractorProperties(
            String model,
            double temperature,
            int maxTokens,
            int maxInputCharacters
    ) {

        public ReceiptExtractorProperties {
            if (model == null || model.isBlank()) {
                throw new IllegalArgumentException("Receipt extractor model must not be blank");
            }

            if (!Double.isFinite(temperature) || temperature < 0.0) {
                throw new IllegalArgumentException("Receipt extractor temperature must not be negative");
            }

            if (maxTokens <= 0) {
                throw new IllegalArgumentException("Receipt extractor max tokens must be positive");
            }

            if (maxInputCharacters <= 0) {
                throw new IllegalArgumentException("Receipt extractor max input characters must be positive");
            }
        }
    }

    /**
     * Settings of the LLM product normalizer, which normalizes and categorizes the printed product names of a receipt
     * that have no stored mapping yet.
     *
     * @param maxTokens the output token limit of the JSON answer for all unknown names of one receipt
     */
    public record ProductNormalizerProperties(
            String model,
            double temperature,
            int maxTokens
    ) {

        public ProductNormalizerProperties {
            if (model == null || model.isBlank()) {
                throw new IllegalArgumentException("Product normalizer model must not be blank");
            }

            if (!Double.isFinite(temperature) || temperature < 0.0) {
                throw new IllegalArgumentException("Product normalizer temperature must not be negative");
            }

            if (maxTokens <= 0) {
                throw new IllegalArgumentException("Product normalizer max tokens must be positive");
            }
        }
    }
}