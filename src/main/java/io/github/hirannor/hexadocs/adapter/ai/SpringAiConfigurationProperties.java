package io.github.hirannor.hexadocs.adapter.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("adapter.ai")
public record SpringAiConfigurationProperties(String provider, ChatProperties chat, EmbeddingProperties embedding, QueryRewriterProperties queryRewriter) {

    public record ChatProperties(String model, double temperature, int maxTokens, RetrievalProperties retrieval) {}

    public record RetrievalProperties(int topK, double similarityThreshold) {}

    public record EmbeddingProperties(String model, String documentPrefix, String queryPrefix) {}

    public record QueryRewriterProperties(String model, double temperature, int maxTokens, int maxQueryLength, int maxAdditionalCharacters) {}
}