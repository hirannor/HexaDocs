package io.github.hirannor.hexadocs.adapter.ai;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;

@Configuration
@ComponentScan
@EnableConfigurationProperties(SpringAiConfigurationProperties.class)
@ConditionalOnProperty(prefix = "adapter.ai", name = "provider", havingValue = "spring-ai")
public class SpringAiConfiguration {

    private static final Logger LOGGER = LoggerFactory.getLogger(SpringAiConfiguration.class);

    @Bean
    ChatClient chatClient(final ChatModel chatModel, final SpringAiConfigurationProperties properties) {
        return ChatClient.builder(chatModel)
                .defaultOptions(ChatOptions.builder()
                        .model(properties.chat().model())
                        .temperature(properties.chat().temperature())
                        .maxTokens(properties.chat().maxTokens()))
                .build();
    }

    @Bean
    ApplicationRunner aiConfigurationLogger(
            final ChatModel chatModel,
            final EmbeddingModel embeddingModel,
            final SpringAiConfigurationProperties properties,
            @Value("${spring.ai.model.chat}") final String chatProvider,
            @Value("${spring.ai.model.embedding}") final String embeddingProvider) {

        return args -> {
            LOGGER.info("AI configuration initialized");
            LOGGER.info("Chat: provider={}, model={}, implementation={}", chatProvider, properties.chat().model(), chatModel.getClass().getSimpleName());
            LOGGER.info("Query rewriter: provider={}, model={}", chatProvider, properties.queryRewriter().model());
            LOGGER.info("Document classifier: provider={}, model={}, maxInputCharacters={}", chatProvider,
                    properties.documentClassifier().model(), properties.documentClassifier().maxInputCharacters());
            LOGGER.info("Receipt extractor: provider={}, model={}, maxInputCharacters={}", chatProvider,
                    properties.receiptExtractor().model(), properties.receiptExtractor().maxInputCharacters());
            LOGGER.info("Embedding: provider={}, model={}, implementation={}", embeddingProvider, properties.embedding().model(), embeddingModel.getClass().getSimpleName());
            LOGGER.info("Retrieval: topK={}, similarityThreshold={}", properties.chat().retrieval().topK(), properties.chat().retrieval().similarityThreshold());
        };
    }
}