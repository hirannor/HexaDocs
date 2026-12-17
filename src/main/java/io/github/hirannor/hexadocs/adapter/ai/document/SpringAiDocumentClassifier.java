package io.github.hirannor.hexadocs.adapter.ai.document;

import io.github.hirannor.hexadocs.adapter.ai.SpringAiConfigurationProperties;
import io.github.hirannor.hexadocs.application.chat.port.prompt.PromptProvider;
import io.github.hirannor.hexadocs.application.chat.port.prompt.PromptType;
import io.github.hirannor.hexadocs.application.document.port.classification.DocumentClassifier;
import io.github.hirannor.hexadocs.domain.document.DocumentType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Classifies a document with the chat model from the leading part of its extracted text. The model must answer with
 * exactly one document type name. Any other output is treated as uncertain and falls back to
 * {@link DocumentType#GENERAL}. Failures of the model call itself are not caught, so the pipeline stage fails.
 */
@Component
class SpringAiDocumentClassifier implements DocumentClassifier {

    private static final Logger LOGGER = LoggerFactory.getLogger(SpringAiDocumentClassifier.class);

    private static final Pattern REASONING_PATTERN = Pattern.compile("(?is)<think>.*?</think>");
    private static final Pattern ENCLOSING_PATTERN = Pattern.compile("^[\\s\"'`*.:]+|[\\s\"'`*.:]+$");

    private final ChatClient chatClient;
    private final PromptProvider promptProvider;
    private final SpringAiConfigurationProperties.DocumentClassifierProperties properties;

    SpringAiDocumentClassifier(final ChatClient chatClient, final PromptProvider promptProvider,
                               final SpringAiConfigurationProperties properties) {
        this.chatClient = chatClient;
        this.promptProvider = promptProvider;
        this.properties = properties.documentClassifier();
    }

    @Override
    public DocumentType classify(final String text) {
        final String excerpt = text.length() > properties.maxInputCharacters()
                ? text.substring(0, properties.maxInputCharacters())
                : text;

        final String systemPrompt = promptProvider.get(PromptType.DOCUMENT_CLASSIFIER_SYSTEM);
        final String userPrompt = promptProvider.get(PromptType.DOCUMENT_CLASSIFIER_USER).formatted(excerpt);

        final String output = chatClient.prompt()
                .options(ChatOptions.builder().temperature(properties.temperature())
                        .maxTokens(properties.maxTokens()).model(properties.model()))
                .system(systemPrompt)
                .user(userPrompt)
                .call()
                .content();

        final DocumentType documentType = parse(output);

        LOGGER.debug("Document classification output parsed | inputCharacters={} | sentCharacters={} | "
                + "documentType={}", text.length(), excerpt.length(), documentType);
        LOGGER.trace("Document classification output | raw={}", output);

        return documentType;
    }

    private DocumentType parse(final String output) {
        if (output == null || output.isBlank()) {
            return fallback("empty output", output);
        }

        final String answer = ENCLOSING_PATTERN.matcher(REASONING_PATTERN.matcher(output).replaceAll(""))
                .replaceAll("")
                .toUpperCase(Locale.ROOT);

        for (final DocumentType documentType : DocumentType.values()) {
            if (documentType.name().equals(answer)) {
                return documentType;
            }
        }

        return fallback("unexpected output", output);
    }

    private DocumentType fallback(final String reason, final String output) {
        LOGGER.warn("Document classification output rejected | reason={} | outputLength={} | using {}", reason,
                output == null ? 0 : output.length(), DocumentType.GENERAL);
        return DocumentType.GENERAL;
    }
}
