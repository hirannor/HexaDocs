package io.github.hirannor.hexadocs.application.document.port.storage.document;

import io.github.hirannor.hexadocs.domain.document.DocumentId;

import java.time.Instant;

/**
 * A document entry present in storage, regardless of whether a registered document exists for it.
 *
 * @param documentId   the identifier the entry is stored under
 * @param lastModified when the entry was last modified
 */
public record StoredDocument(DocumentId documentId, Instant lastModified) {
}
