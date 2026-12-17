package io.github.hirannor.hexadocs.domain.document;

/**
 * The business type of a document, determined from its extracted content. It selects how the content is processed,
 * independently of the media type, which selects how the content is extracted.
 */
public enum DocumentType {

    /**
     * Any document without a more specific type. Also the type of a document that has not been classified yet, and
     * the fallback for uncertain classifications.
     */
    GENERAL,

    /**
     * A purchase receipt.
     */
    RECEIPT
}
