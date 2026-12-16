package io.github.hirannor.hexadocs.application.chat.usecase;

import io.github.hirannor.hexadocs.domain.conversation.ConversationId;

public record Answer(String content, ConversationId conversationId) {
    public static Answer of(final String content, final ConversationId conversationId) {
        return new Answer(content, conversationId);
    }
}