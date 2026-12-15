package io.github.hirannor.hexadocs.application.chat.port.prompt;

import java.util.List;

/**
 * Creates prompts used by the chat application.
 */
public interface ChatPromptFactory {

    /**
     * Creates a prompt for answering a specific question using retrieved document context.
     *
     * @param question the standalone user question
     * @param context  relevant document context
     * @return the formatted prompt
     */
    String specificQuestion(String question, String context);

    /**
     * Creates a prompt for analyzing a document section in relation to a question.
     *
     * @param question the standalone user question
     * @param context  the document section to analyze
     * @return the formatted prompt
     */
    String documentAnalysis(String question, String context);

    /**
     * Creates a prompt for answering a document-wide question using document evidence.
     * The evidence may consist of original document content or intermediate document analyses.
     *
     * @param question the standalone user question
     * @param evidence the document content or intermediate analyses
     * @return the formatted prompt
     */
    String documentWide(String question, List<String> evidence);

    /**
     * Returns the system prompt.
     *
     * @return the system prompt
     */
    String system();
}