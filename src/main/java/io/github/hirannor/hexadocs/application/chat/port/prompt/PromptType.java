package io.github.hirannor.hexadocs.application.chat.port.prompt;

/**
 * Identifies a prompt used by the chat application or by document classification.
 */
public enum PromptType {

    /**
     * Defines the general behavior and constraints of the language model.
     */
    SYSTEM,

    /**
     * Analyzes a single section of a document in relation to a question.
     */
    DOCUMENT_ANALYSIS,

    /**
     * Synthesizes a final answer from multiple document analyses.
     */
    DOCUMENT_WIDE,

    /**
     * Replaces pronouns, relative terms, and implicit context in a user query with explicit entities.
     */
    QUERY_REWRITER_USER,

    /**
     * Instructs the language model on how to reformulate multi-turn user queries for optimal vector retrieval.
     */
    QUERY_REWRITER_SYSTEM,

    /**
     * Answers a specific user question using relevant document context retrieved from the knowledge base.
     */
    SPECIFIC_QUESTION,

    /**
     * Instructs the language model to classify a document by type from its extracted text.
     */
    DOCUMENT_CLASSIFIER_SYSTEM,

    /**
     * Presents a document's extracted text for classification.
     */
    DOCUMENT_CLASSIFIER_USER,

    /**
     * Instructs the language model to copy the printed values of a receipt from its extracted text.
     */
    RECEIPT_EXTRACTOR_SYSTEM,

    /**
     * Presents a receipt's extracted text and the required output format for receipt extraction.
     */
    RECEIPT_EXTRACTOR_USER,

    /**
     * Instructs the language model to normalize printed receipt product names and assign each one a category.
     */
    PRODUCT_NORMALIZER_SYSTEM,

    /**
     * Presents the merchant, the category set, the numbered printed product names and the required output format for
     * product normalization.
     */
    PRODUCT_NORMALIZER_USER
}