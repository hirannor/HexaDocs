package io.github.hirannor.hexadocs.adapter.web.rest.document;

import io.github.hirannor.hexadocs.application.ingestionjob.usecase.IngestionJobDisplaying;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/documents")
class DocumentIngestionController {

    private final IngestionJobDisplaying ingestionJobs;

    DocumentIngestionController(final IngestionJobDisplaying ingestionJobs) {
        this.ingestionJobs = ingestionJobs;
    }

    @GetMapping("/{documentId}/ingestion")
    public ResponseEntity<DocumentIngestionStatusResponse> displayIngestion(@PathVariable final String documentId) {
        final DocumentId id = DocumentId.from(documentId);

        return ResponseEntity.ok(
                new IngestionJobToStatusResponseMapper(id).apply(ingestionJobs.displayByDocumentId(id)));
    }
}
