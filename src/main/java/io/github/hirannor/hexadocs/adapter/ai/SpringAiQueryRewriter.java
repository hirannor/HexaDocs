package io.github.hirannor.hexadocs.adapter.ai;

import io.github.hirannor.hexadocs.application.chat.port.conversation.ConversationMessage;
import io.github.hirannor.hexadocs.application.chat.port.prompt.PromptProvider;
import io.github.hirannor.hexadocs.application.chat.port.prompt.PromptType;
import io.github.hirannor.hexadocs.application.chat.port.query.rewriter.QueryRewriter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.regex.Pattern;

@Component
class SpringAiQueryRewriter implements QueryRewriter {

    private static final Logger LOGGER = LoggerFactory.getLogger(SpringAiQueryRewriter.class);

    private static final String MODEL = "mistral";
    private static final double TEMPERATURE = 0.0;
    private static final int MAX_TOKENS = 96;
    private static final int MAX_QUERY_LENGTH = 300;
    private static final int MAX_ADDITIONAL_CHARACTERS = 100;

    private static final Pattern COMMENTARY_PATTERN = Pattern.compile(
            "(?i)\\(\\s*assuming\\b|\\b(?:rewritten question|standalone question|original question|conversation history)\\s*:"
    );

    private static final Pattern CITATION_PATTERN = Pattern.compile(
            "(?i)\\[\\s*(?:source|page|chunk)\\b[^\\]]*]"
    );

    private final ChatClient chatClient;
    private final PromptProvider promptProvider;

    SpringAiQueryRewriter(final ChatClient chatClient, final PromptProvider promptProvider) {
        this.chatClient = chatClient;
        this.promptProvider = promptProvider;
    }

    @Override
    public String rewrite(final String question, final List<ConversationMessage> history) {
        if (history.isEmpty()) {
            return question;
        }

        final String conversation = formatHistory(history);
        final String systemPrompt = promptProvider.get(PromptType.QUERY_REWRITER_SYSTEM);
        final String userPrompt = promptProvider.get(PromptType.QUERY_REWRITER_USER).formatted(conversation, question);

        final String rewrittenQuery = chatClient.prompt()
                .options(ChatOptions.builder().temperature(TEMPERATURE).maxTokens(MAX_TOKENS).model(MODEL))
                .system(systemPrompt)
                .user(userPrompt)
                .call()
                .content();

        final String sanitizedQuery = sanitize(rewrittenQuery, question);

        LOGGER.debug("Query rewriting completed | originalLength={} | rewrittenLength={} | changed={}", question.length(), sanitizedQuery.length(), !question.equals(sanitizedQuery));
        LOGGER.trace("Query rewriting content | original={} | raw={} | sanitized={}", question, rewrittenQuery, sanitizedQuery);

        return sanitizedQuery;
    }

    private String formatHistory(final List<ConversationMessage> history) {
        final StringBuilder builder = new StringBuilder();

        for (final ConversationMessage message : history) {
            builder.append(message.role()).append(": ").append(message.content()).append('\n');
        }

        return builder.toString();
    }

    private String sanitize(final String rewrittenQuery, final String originalQuestion) {
        if (rewrittenQuery == null || rewrittenQuery.isBlank()) {
            return fallback(originalQuestion, "empty content");
        }

        final String stripped = rewrittenQuery.strip();

        if (stripped.lines().count() != 1) {
            return fallback(originalQuestion, "multiline content");
        }

        final String query = stripped.replaceAll("\\s+", " ").strip();

        if (query.equals(originalQuestion.strip())) {
            return originalQuestion;
        }

        if (query.isBlank() || query.length() > MAX_QUERY_LENGTH) {
            return fallback(originalQuestion, "invalid query length");
        }

        if (query.length() - originalQuestion.length() > MAX_ADDITIONAL_CHARACTERS) {
            return fallback(originalQuestion, "excessive query expansion");
        }

        if (COMMENTARY_PATTERN.matcher(query).find()) {
            return fallback(originalQuestion, "unexpected commentary");
        }

        if (CITATION_PATTERN.matcher(query).find()) {
            return fallback(originalQuestion, "unexpected citation");
        }

        if (originalQuestion.strip().endsWith("?") && !query.endsWith("?")) {
            return fallback(originalQuestion, "unexpected question format");
        }

        return query;
    }

    private String fallback(final String originalQuestion, final String reason) {
        LOGGER.debug("Query rewriting rejected | reason={} | using original question", reason);
        return originalQuestion;
    }
}