package io.github.hirannor.hexadocs.application.receipt.event;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings of receipt processing.
 *
 * @param indexingEnabled whether a receipt is also indexed for chat (RAG) after its structured data has been stored.
 *                        When disabled, the ingestion job completes as soon as the structured data is stored, and the
 *                        receipt is not found by vector search.
 */
@ConfigurationProperties(prefix = "receipt")
record ReceiptProcessingProperties(boolean indexingEnabled) {
}
