package io.github.hirannor.hexadocs.application.chat.service;

import io.github.hirannor.hexadocs.application.chat.port.LlmClient;
import io.github.hirannor.hexadocs.application.chat.port.conversation.ConversationMemory;
import io.github.hirannor.hexadocs.application.chat.port.conversation.ConversationMessage;
import io.github.hirannor.hexadocs.application.chat.port.prompt.ChatPromptFactory;
import io.github.hirannor.hexadocs.application.chat.port.query.classifier.QueryClassifier;
import io.github.hirannor.hexadocs.application.chat.port.query.classifier.QueryType;
import io.github.hirannor.hexadocs.application.chat.port.query.rewriter.QueryRewriter;
import io.github.hirannor.hexadocs.application.chat.usecase.Answer;
import io.github.hirannor.hexadocs.application.chat.usecase.AskQuestion;
import io.github.hirannor.hexadocs.application.chat.usecase.QuestionAsking;
import io.github.hirannor.hexadocs.application.document.port.storage.content.DocumentChunk;
import io.github.hirannor.hexadocs.application.document.port.storage.content.DocumentContentReader;
import io.github.hirannor.hexadocs.application.document.port.storage.knowledge.ContextChunk;
import io.github.hirannor.hexadocs.application.document.port.storage.knowledge.KnowledgeStore;
import io.github.hirannor.hexadocs.application.document.port.storage.knowledge.VectorQuery;
import io.github.hirannor.hexadocs.application.document.port.storage.knowledge.VectorSearchResult;
import io.github.hirannor.hexadocs.domain.conversation.Conversation;
import io.github.hirannor.hexadocs.domain.conversation.ConversationId;
import io.github.hirannor.hexadocs.domain.conversation.ConversationNotFound;
import io.github.hirannor.hexadocs.domain.conversation.ConversationRepository;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.infrastructure.messaging.MessagePublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;

@Service
class ChatService implements QuestionAsking {

    private static final Logger LOGGER = LoggerFactory.getLogger(ChatService.class);

    private static final String DOCUMENT_ID_METADATA_KEY = "documentId";
    private static final String PAGE_NUMBER_METADATA_KEY = "pageNumber";
    private static final String CHUNK_ORDER_METADATA_KEY = "chunkOrder";

    private static final String UNKNOWN_ANSWER = "I don't know based on the provided documents.";
    private static final String NO_RELEVANT_INFORMATION = "NO_RELEVANT_INFORMATION";

    private static final int MAX_QUERY_REWRITER_HISTORY_MESSAGES = 6;

    private final ConversationRepository conversationRepository;
    private final KnowledgeStore knowledgeStore;
    private final DocumentContentReader documentContentReader;
    private final LlmClient llm;
    private final QueryClassifier queryClassifier;
    private final QueryRewriter queryRewriter;
    private final MessagePublisher messages;
    private final ChatPromptFactory promptFactory;
    private final ContextBuilder context;
    private final ConversationMemory conversationMemory;

    ChatService(final ConversationRepository conversationRepository,
                final KnowledgeStore knowledgeStore,
                final DocumentContentReader documentContentReader,
                final LlmClient llm,
                final QueryClassifier queryClassifier,
                final QueryRewriter queryRewriter,
                final MessagePublisher messages,
                final ChatPromptFactory promptFactory,
                final ContextBuilder context,
                final ConversationMemory conversationMemory) {
        this.conversationRepository = conversationRepository;
        this.knowledgeStore = knowledgeStore;
        this.documentContentReader = documentContentReader;
        this.llm = llm;
        this.queryClassifier = queryClassifier;
        this.queryRewriter = queryRewriter;
        this.messages = messages;
        this.promptFactory = promptFactory;
        this.context = context;
        this.conversationMemory = conversationMemory;
    }

    @Override
    public Answer ask(final AskQuestion command) {
        final Conversation conversation = conversationRepository.findById(command.conversationId())
                .orElseThrow(() -> new ConversationNotFound("Conversation not found with id: " + command.conversationId().asText()));

        final KnowledgeBaseId knowledgeBaseId = conversation.knowledgeBaseId();
        final String conversationId = command.conversationId().asText();
        final String question = command.question();

        LOGGER.info("Received question | conversationId={} | knowledgeBaseId={} | questionLength={}", conversationId, knowledgeBaseId.asText(), question.length());

        final List<ConversationMessage> conversationHistory = conversationMemory.get(conversationId);
        final QueryType originalQueryType = queryClassifier.classify(question);

        final String rewrittenQuery = originalQueryType == QueryType.DOCUMENT_WIDE
                ? question
                : rewriteQuestion(question, conversationHistory);

        final QueryType queryType = originalQueryType == QueryType.DOCUMENT_WIDE || question.equals(rewrittenQuery)
                ? originalQueryType
                : queryClassifier.classify(rewrittenQuery);

        LOGGER.info("Question classified | queryType={} | conversationId={} | knowledgeBaseId={}", queryType, conversationId, knowledgeBaseId.asText());

        final Answer answer = switch (queryType) {
            case SPECIFIC -> answerSpecificQuestion(knowledgeBaseId, command.conversationId(),  rewrittenQuery);
            case DOCUMENT_WIDE -> answerDocumentWideQuestion(knowledgeBaseId, command.conversationId(), rewrittenQuery);
        };

        conversationMemory.add(conversationId, List.of(ConversationMessage.user(question), ConversationMessage.assistant(answer.content())));

        messages.publish(AnswerGenerated.record(answer));

        LOGGER.info("Question answered | conversationId={} | knowledgeBaseId={} | answerLength={}", conversationId, knowledgeBaseId.asText(), answer.content().length());

        return answer;
    }

    private String rewriteQuestion(final String question, final List<ConversationMessage> conversationHistory) {
        if (conversationHistory.isEmpty()) {
            return question;
        }

        final List<ConversationMessage> rewriterHistory = limitHistory(conversationHistory);
        final String rewrittenQuery = queryRewriter.rewrite(question, rewriterHistory);

        if (rewrittenQuery == null || rewrittenQuery.isBlank()) {
            LOGGER.debug("Query rewriting returned empty result, using original question");
            return question;
        }

        LOGGER.debug("Query rewritten | originalLength={} | rewrittenLength={}", question.length(), rewrittenQuery.length());

        return rewrittenQuery;
    }

    private Answer answerSpecificQuestion(final KnowledgeBaseId knowledgeBaseId, final ConversationId conversationId, final String question) {
        final List<VectorSearchResult> results = knowledgeStore.search(new VectorQuery(question, knowledgeBaseId));

        LOGGER.debug("Specific question retrieval | resultCount={}", results.size());

        if (results.isEmpty()) {
            return createFallbackAnswer(conversationId);
        }

        final String builtContext = context.build(results);

        if (builtContext.isBlank()) {
            return createFallbackAnswer(conversationId);
        }

        return Answer.of(llm.generate(promptFactory.system(), promptFactory.specificQuestion(question, builtContext)), conversationId);
    }

    private Answer answerDocumentWideQuestion(final KnowledgeBaseId knowledgeBaseId, final ConversationId conversationId, final String question) {
        final List<DocumentChunk> chunks = documentContentReader.readAll(knowledgeBaseId)
                .stream()
                .sorted(Comparator.comparing(this::extractDocumentId).thenComparingInt(this::extractPageNumber).thenComparingInt(this::extractChunkOrder))
                .toList();

        LOGGER.debug("Document-wide processing | chunkCount={}", chunks.size());

        if (chunks.isEmpty()) {
            return createFallbackAnswer(conversationId);
        }

        final List<String> windows = context.buildWindows(chunks);

        LOGGER.debug("Document-wide processing | windowCount={}", windows.size());

        if (windows.isEmpty()) {
            return createFallbackAnswer(conversationId);
        }

        if (windows.size() == 1) {
            LOGGER.debug("Document-wide processing | using single-window optimization");

            return Answer.of(llm.generate(promptFactory.system(), promptFactory.documentWide(question, windows)), conversationId);
        }

        final List<String> analyses = windows.stream()
                .map(window -> analyzeDocumentWindow(question, window))
                .filter(this::isRelevantAnalysis)
                .toList();

        LOGGER.debug("Document-wide processing | analysisCount={}", analyses.size());

        if (analyses.isEmpty()) {
            return createFallbackAnswer(conversationId);
        }

        return Answer.of(llm.generate(promptFactory.system(), promptFactory.documentWide(question, analyses)), conversationId);
    }

    private String analyzeDocumentWindow(final String question, final String context) {
        return llm.generate(promptFactory.system(), promptFactory.documentAnalysis(question, context));
    }

    private List<ConversationMessage> limitHistory(final List<ConversationMessage> history) {
        if (history.size() <= MAX_QUERY_REWRITER_HISTORY_MESSAGES) {
            return history;
        }

        return history.subList(history.size() - MAX_QUERY_REWRITER_HISTORY_MESSAGES, history.size());
    }

    private boolean isRelevantAnalysis(final String analysis) {
        if (analysis == null || analysis.isBlank()) {
            return false;
        }

        return !NO_RELEVANT_INFORMATION.equalsIgnoreCase(analysis.trim());
    }

    private String extractDocumentId(final ContextChunk chunk) {
        final Object value = chunk.metadata().get(DOCUMENT_ID_METADATA_KEY);

        return value != null ? value.toString() : "";
    }

    private int extractPageNumber(final ContextChunk chunk) {
        return extractNumericMetadata(chunk, PAGE_NUMBER_METADATA_KEY);
    }

    private int extractChunkOrder(final ContextChunk chunk) {
        return extractNumericMetadata(chunk, CHUNK_ORDER_METADATA_KEY);
    }

    private int extractNumericMetadata(final ContextChunk chunk, final String key) {
        final Object value = chunk.metadata().get(key);

        if (value instanceof Number number) {
            return number.intValue();
        }

        if (value instanceof String text) {
            try {
                return Integer.parseInt(text);
            } catch (final NumberFormatException e) {
                return Integer.MAX_VALUE;
            }
        }

        return Integer.MAX_VALUE;
    }

    private Answer createFallbackAnswer(final ConversationId conversationId) {
        return Answer.of(UNKNOWN_ANSWER, conversationId);
    }
}