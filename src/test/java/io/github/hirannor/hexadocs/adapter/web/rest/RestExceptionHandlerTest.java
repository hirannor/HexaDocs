package io.github.hirannor.hexadocs.adapter.web.rest;

import io.github.hirannor.hexadocs.domain.conversation.ConversationNotFound;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseNotFound;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import static org.assertj.core.api.Assertions.assertThat;

class RestExceptionHandlerTest {

    private final RestExceptionHandler handler = new RestExceptionHandler();

    @Test
    void mapsKnowledgeBaseNotFoundTo404() {
        assertError(handler.handleNotFound(new KnowledgeBaseNotFound("Knowledge base not found with id x")),
                HttpStatus.NOT_FOUND, "Knowledge base not found with id x");
    }

    @Test
    void mapsConversationNotFoundTo404() {
        assertError(handler.handleNotFound(new ConversationNotFound("missing")), HttpStatus.NOT_FOUND, "missing");
    }

    @Test
    void mapsIllegalArgumentTo400() {
        assertError(handler.handleBadRequest(new IllegalArgumentException("File is empty")), HttpStatus.BAD_REQUEST,
                "File is empty");
    }

    @Test
    void hidesDetailsOfUnexpectedErrors() {
        final ResponseEntity<Object> response = handler.handleUnexpected(
                new IllegalStateException("jdbc:postgresql://db/secret C:\\storage\\file.pdf"));

        assertError(response, HttpStatus.INTERNAL_SERVER_ERROR, RestExceptionHandler.UNEXPECTED_ERROR_MESSAGE);
    }

    @Test
    void keepsFrameworkStatusForMethodNotAllowed() throws Exception {
        final ResponseEntity<Object> response = handler.handleException(
                new HttpRequestMethodNotSupportedException("GET"), null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
        assertThat(response.getBody()).isInstanceOf(ErrorResponse.class);
        assertThat(((ErrorResponse) response.getBody()).status()).isEqualTo(405);
    }

    @Test
    void keepsFrameworkStatusForPayloadTooLarge() throws Exception {
        final ResponseEntity<Object> response = handler.handleException(new MaxUploadSizeExceededException(1L), null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONTENT_TOO_LARGE);
        assertThat(((ErrorResponse) response.getBody()).error()).isNotBlank();
    }

    private static void assertError(final ResponseEntity<Object> response, final HttpStatus status,
                                    final String message) {
        assertThat(response.getStatusCode()).isEqualTo(status);
        assertThat(response.getBody()).isEqualTo(new ErrorResponse(status.value(), status.getReasonPhrase(), message));
    }
}
