package io.github.hirannor.hexadocs.application.document.service;

import io.github.hirannor.hexadocs.application.document.port.chunking.Chunk;
import io.github.hirannor.hexadocs.application.document.port.chunking.TextChunker;
import io.github.hirannor.hexadocs.application.document.port.extraction.ExtractedPage;
import io.github.hirannor.hexadocs.application.document.port.extraction.ExtractionMethod;
import io.github.hirannor.hexadocs.application.document.port.storage.documenttext.DocumentTextStorage;
import io.github.hirannor.hexadocs.application.document.port.storage.knowledge.KnowledgeStore;
import io.github.hirannor.hexadocs.application.document.port.storage.knowledge.VectorDocument;
import io.github.hirannor.hexadocs.application.document.port.storage.knowledge.VectorDocumentFactory;
import io.github.hirannor.hexadocs.application.document.usecase.DocumentVectorIndexed;
import io.github.hirannor.hexadocs.application.document.usecase.IndexDocument;
import io.github.hirannor.hexadocs.domain.document.Document;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.document.DocumentLanguage;
import io.github.hirannor.hexadocs.domain.document.DocumentMetadataRepository;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobId;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.infrastructure.messaging.MessagePublisher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DocumentVectorIndexingServiceTest {

    private final DocumentId documentId = DocumentId.generate();
    private final KnowledgeBaseId knowledgeBaseId = KnowledgeBaseId.generate();
    private final IngestionJobId jobId = IngestionJobId.generate();

    private KnowledgeStore knowledgeStore;
    private MessagePublisher messages;
    private DocumentVectorIndexingService service;

    @BeforeEach
    void setUp() {
        final VectorDocumentFactory vectors = mock(VectorDocumentFactory.class);
        final TextChunker chunker = mock(TextChunker.class);
        final DocumentTextStorage texts = mock(DocumentTextStorage.class);
        final DocumentMetadataRepository documents = mock(DocumentMetadataRepository.class);
        knowledgeStore = mock(KnowledgeStore.class);
        messages = mock(MessagePublisher.class);

        when(documents.findById(documentId)).thenReturn(Optional.of(
                new Document(documentId, knowledgeBaseId, "doc.pdf", null, DocumentLanguage.ENGLISH,
                        io.github.hirannor.hexadocs.domain.document.DocumentMediaType.PDF,
                    io.github.hirannor.hexadocs.domain.document.DocumentType.GENERAL)));
        when(texts.load(documentId)).thenReturn(List.of(new ExtractedPage(1, "text", ExtractionMethod.TEXT_LAYER)));
        // 25 chunks -> two batches (20 + 5)
        when(chunker.chunk(any())).thenReturn(IntStream.range(0, 25)
                .mapToObj(i -> Chunk.of(documentId, 1, "chunk " + i, i, ExtractionMethod.TEXT_LAYER)).toList());
        when(vectors.create(anyList(), eq(documentId), eq(knowledgeBaseId))).thenAnswer(invocation -> {
            final List<Chunk> batch = invocation.getArgument(0);
            return batch.stream().map(this::vector).toList();
        });

        service = new DocumentVectorIndexingService(vectors, chunker, texts, documents, knowledgeStore, messages);
    }

    @Test
    void obsoleteVectorsAreRemovedAfterAllBatchesAreStored() {
        service.index(IndexDocument.issue(jobId, knowledgeBaseId, documentId));

        final Set<String> expectedIds = Set.copyOf(IntStream.range(0, 25).mapToObj(this::idOf).toList());

        final InOrder order = inOrder(knowledgeStore, messages);
        order.verify(knowledgeStore, times(2)).store(anyList());
        order.verify(knowledgeStore).removeObsolete(documentId, expectedIds);
        order.verify(messages).publish(any(DocumentVectorIndexed.class));
    }

    @Test
    void failedStoreKeepsExistingVectorsAndPublishesFailure() {
        doThrow(new IllegalStateException("embedding model unavailable")).when(knowledgeStore).store(anyList());

        service.index(IndexDocument.issue(jobId, knowledgeBaseId, documentId));

        verify(knowledgeStore, never()).removeObsolete(any(), any());
        verify(messages).publish(any(DocumentVectorIndexingFailed.class));
        verify(messages, never()).publish(any(DocumentVectorIndexed.class));
    }

    @Test
    void failureWithoutMessagePublishesTheExceptionClassName() {
        doThrow(new NullPointerException()).when(knowledgeStore).store(anyList());

        service.index(IndexDocument.issue(jobId, knowledgeBaseId, documentId));

        final ArgumentCaptor<DocumentVectorIndexingFailed> failed =
                ArgumentCaptor.forClass(DocumentVectorIndexingFailed.class);
        verify(messages).publish(failed.capture());
        assertEquals("java.lang.NullPointerException", failed.getValue().error());
    }

    private VectorDocument vector(final Chunk chunk) {
        return VectorDocument.empty().id(idOf(chunk.order())).chunkId(chunk.id()).chunkHash(chunk.contentHash())
                .chunkOrder(chunk.order()).documentId(documentId).knowledgeBaseId(knowledgeBaseId)
                .content(chunk.content()).assemble();
    }

    private String idOf(final int order) {
        return UUID.nameUUIDFromBytes((documentId.asText() + ":" + order).getBytes()).toString();
    }
}
