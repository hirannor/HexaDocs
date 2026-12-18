package io.github.hirannor.hexadocs.adapter.web.rest;

import io.github.hirannor.hexadocs.domain.conversation.ConversationNotFound;
import io.github.hirannor.hexadocs.domain.document.UnsupportedDocumentMediaType;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseNotFound;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptNotFound;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptReviewConflict;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RestExceptionHandlerTest {

    private final RestExceptionHandler handler = new RestExceptionHandler();

    @Test
    void mapsKnowledgeBaseNotFoundTo404() {
        assertProblem(handler.handleNotFound(new KnowledgeBaseNotFound("Knowledge base not found with id x")),
                HttpStatus.NOT_FOUND, "Knowledge base not found with id x");
    }

    @Test
    void mapsConversationNotFoundTo404() {
        assertProblem(handler.handleNotFound(new ConversationNotFound("missing")), HttpStatus.NOT_FOUND, "missing");
    }

    @Test
    void mapsReceiptNotFoundTo404() {
        assertProblem(handler.handleNotFound(new ReceiptNotFound("Receipt not found: x")), HttpStatus.NOT_FOUND,
                "Receipt not found: x");
    }

    @Test
    void mapsReceiptReviewConflictTo409() {
        assertProblem(handler.handleConflict(new ReceiptReviewConflict("Receipt x is not a suspected duplicate")),
                HttpStatus.CONFLICT, "Receipt x is not a suspected duplicate");
    }

    @Test
    void mapsUnsupportedMediaTypeTo415() {
        assertProblem(handler.handleUnsupportedMediaType(new UnsupportedDocumentMediaType("Unsupported file type")),
                HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Unsupported file type");
    }

    @Test
    void mapsIllegalArgumentTo400() {
        assertProblem(handler.handleBadRequest(new IllegalArgumentException("File is empty")),
                HttpStatus.BAD_REQUEST, "File is empty");
    }

    @Test
    void hidesDetailsOfUnexpectedErrors() {
        final ProblemDetail problem = handler.handleUnexpected(
                new IllegalStateException("jdbc:postgresql://db/secret C:\\storage\\file.pdf"));

        assertProblem(problem, HttpStatus.INTERNAL_SERVER_ERROR, RestExceptionHandler.UNEXPECTED_ERROR_DETAIL);
    }

    @Test
    void keepsFrameworkStatusAndHeadersForMethodNotAllowed() throws Exception {
        final ResponseEntity<Object> response = handler.handleException(
                new HttpRequestMethodNotSupportedException("DELETE", List.of("GET", "POST")), null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
        assertThat(response.getHeaders().getAllow()).isNotEmpty();
        assertThat(response.getBody()).isInstanceOf(ProblemDetail.class);
    }

    @Test
    void keepsFrameworkStatusForPayloadTooLarge() throws Exception {
        final ResponseEntity<Object> response = handler.handleException(new MaxUploadSizeExceededException(1L), null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONTENT_TOO_LARGE);
        assertThat(response.getBody()).isInstanceOf(ProblemDetail.class);
    }

    @Test
    void sanitizesFrameworkServerErrors() throws Exception {
        final ResponseEntity<Object> response = handler.handleException(
                new org.springframework.web.context.request.async.AsyncRequestTimeoutException(), null);

        assertThat(response.getStatusCode().is5xxServerError()).isTrue();
        assertThat(((ProblemDetail) response.getBody()).getDetail())
                .isEqualTo(RestExceptionHandler.UNEXPECTED_ERROR_DETAIL);
    }

    private static void assertProblem(final ProblemDetail problem, final HttpStatus status, final String detail) {
        assertThat(problem.getStatus()).isEqualTo(status.value());
        assertThat(problem.getDetail()).isEqualTo(detail);
    }
}
