package io.github.hirannor.hexadocs.application.document.port.storage.knowledge;

import io.github.hirannor.hexadocs.application.document.port.chunking.Chunk;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Component
class DefaultVectorDocumentFactory implements VectorDocumentFactory {

    @Override
    public List<VectorDocument> create(final List<Chunk> chunks, final DocumentId documentId,
                                       final KnowledgeBaseId knowledgeBaseId) {
        final List<VectorDocument> result = new ArrayList<>(chunks.size());

        for (final Chunk chunk : chunks) {
            result.add(
                    VectorDocument.empty().id(vectorId(documentId, chunk.order())).chunkId(chunk.id())
                            .chunkHash(chunk.contentHash()).chunkOrder(chunk.order())
                            .documentId(documentId).knowledgeBaseId(knowledgeBaseId).content(chunk.content())
                            .metadata("pageNumber", chunk.pageNumber()).metadata("chunkOrder", chunk.order())
                            .metadata("extractionMethod", chunk.extractionMethod().name()).assemble());
        }

        return result;
    }

    /**
     * Name-based UUID from the document and the chunk position, so re-indexing a document upserts its chunks in
     * place instead of adding duplicates.
     */
    private String vectorId(final DocumentId documentId, final int chunkOrder) {
        final String name = documentId.asText() + ":" + chunkOrder;

        return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)).toString();
    }
}
