package io.github.hirannor.hexadocs.application.document.port.storage.knowledge;

import io.github.hirannor.hexadocs.application.document.port.chunking.Chunk;
import io.github.hirannor.hexadocs.application.document.port.extraction.ExtractionMethod;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DefaultVectorDocumentFactoryTest {

    private final DefaultVectorDocumentFactory factory = new DefaultVectorDocumentFactory();
    private final DocumentId documentId = DocumentId.generate();
    private final KnowledgeBaseId knowledgeBaseId = KnowledgeBaseId.generate();

    @Test
    void vectorIdsAreStableAcrossRuns() {
        final List<Chunk> chunks = List.of(chunk(documentId, 0, "first"), chunk(documentId, 1, "second"));

        final List<String> firstRun = ids(factory.create(chunks, documentId, knowledgeBaseId));
        final List<String> secondRun = ids(factory.create(chunks, documentId, knowledgeBaseId));

        assertThat(firstRun).containsExactlyElementsOf(secondRun).doesNotHaveDuplicates();
    }

    @Test
    void vectorIdIsValidUuidDerivedFromDocumentAndChunkOrder() {
        final VectorDocument vector = factory.create(List.of(chunk(documentId, 7, "text")), documentId,
                knowledgeBaseId).getFirst();

        assertThat(UUID.fromString(vector.id()))
                .isEqualTo(UUID.nameUUIDFromBytes((documentId.asText() + ":7").getBytes()));
    }

    @Test
    void sameChunkOrderKeepsItsIdWhenContentChanges() {
        final String before = factory.create(List.of(chunk(documentId, 3, "old text")), documentId,
                knowledgeBaseId).getFirst().id();
        final String after = factory.create(List.of(chunk(documentId, 3, "new text")), documentId,
                knowledgeBaseId).getFirst().id();

        assertThat(after).isEqualTo(before);
    }

    @Test
    void sameChunkOrderOfAnotherDocumentGetsAnotherId() {
        final DocumentId otherDocument = DocumentId.generate();

        final String id = factory.create(List.of(chunk(documentId, 0, "text")), documentId,
                knowledgeBaseId).getFirst().id();
        final String otherId = factory.create(List.of(chunk(otherDocument, 0, "text")), otherDocument,
                knowledgeBaseId).getFirst().id();

        assertThat(otherId).isNotEqualTo(id);
    }

    @Test
    void metadataKeysAreUnchanged() {
        final VectorDocument vector = factory.create(List.of(chunk(documentId, 2, "text")), documentId,
                knowledgeBaseId).getFirst();

        assertThat(vector.metadata()).containsKeys("documentId", "knowledgeBaseId", "pageNumber", "chunkOrder",
                "chunkId", "chunkHash", "extractionMethod");
    }

    private Chunk chunk(final DocumentId document, final int order, final String content) {
        return Chunk.of(document, 1, content, order, ExtractionMethod.TEXT_LAYER);
    }

    private List<String> ids(final List<VectorDocument> vectors) {
        return vectors.stream().map(VectorDocument::id).toList();
    }
}
