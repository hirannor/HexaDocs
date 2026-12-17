package io.github.hirannor.hexadocs.adapter.ai.prompt;

import io.github.hirannor.hexadocs.application.chat.port.prompt.ChatPromptFactory;
import io.github.hirannor.hexadocs.application.chat.port.prompt.PromptProvider;
import io.github.hirannor.hexadocs.application.chat.port.prompt.PromptType;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
class DefaultChatPromptFactory implements ChatPromptFactory {

    private final PromptProvider promptProvider;

    DefaultChatPromptFactory(final PromptProvider promptProvider) {
        this.promptProvider = promptProvider;
    }

    @Override
    public String system() {
        return promptProvider.get(PromptType.SYSTEM);
    }

    @Override
    public String specificQuestion(final String question, final String context) {
        return promptProvider.get(PromptType.SPECIFIC_QUESTION).formatted(context, question);
    }

    @Override
    public String documentAnalysis(final String question, final String context) {
        return promptProvider.get(PromptType.DOCUMENT_ANALYSIS).formatted(context, question);
    }

    @Override
    public String documentWide(final String question, final List<String> evidence) {
        return promptProvider.get(PromptType.DOCUMENT_WIDE).formatted(String.join("\n\n---\n\n", evidence), question);
    }
}