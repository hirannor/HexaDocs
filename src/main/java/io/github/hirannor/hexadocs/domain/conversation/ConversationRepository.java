package io.github.hirannor.hexadocs.domain.conversation;

import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;

import java.util.List;
import java.util.Optional;

/**
 * Stores and loads {@link Conversation} aggregates, the chat sessions held against a knowledge base.
 */
public interface ConversationRepository {

    /**
     * Stores a conversation, creating or updating it.
     *
     * @param conversation the conversation to store
     * @return the conversation as stored
     */
    Conversation save(final Conversation conversation);

    /**
     * Finds a conversation by its identifier.
     *
     * @param id the conversation's identifier
     * @return the conversation, or empty if it does not exist
     */
    Optional<Conversation> findById(final ConversationId id);

    /**
     * Finds all conversations held against a knowledge base.
     *
     * @param knowledgeBaseId the knowledge base's identifier
     * @return the knowledge base's conversations, empty if it has none
     */
    List<Conversation> findByKnowledgeBaseId(final KnowledgeBaseId knowledgeBaseId);
}
