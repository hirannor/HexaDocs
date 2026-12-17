package io.github.hirannor.hexadocs.adapter.web.rest.document;

/**
 * Progress of a document's ingestion pipeline. {@code state} is one of {@code QUEUED}, {@code EXTRACTING},
 * {@code CLASSIFYING}, {@code INDEXING}, {@code COMPLETED} or {@code FAILED}. {@code finished} is true for the last two, and
 * {@code error} is set only for {@code FAILED}.
 */
public record DocumentIngestionStatusResponse(String documentId, String state, boolean finished, String error) {
}
