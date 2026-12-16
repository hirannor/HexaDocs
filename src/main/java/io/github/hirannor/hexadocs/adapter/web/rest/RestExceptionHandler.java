package io.github.hirannor.hexadocs.adapter.web.rest;

import io.github.hirannor.hexadocs.domain.conversation.ConversationNotFound;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseNotFound;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Maps exceptions to HTTP statuses for the REST adapter. Spring MVC's own exceptions (405, 413, missing
 * parameters, unreadable bodies, ...) keep their framework status and only get the common body.
 */
@RestControllerAdvice
class RestExceptionHandler extends ResponseEntityExceptionHandler {
    private static final Logger LOGGER = LoggerFactory.getLogger(RestExceptionHandler.class);

    static final String UNEXPECTED_ERROR_MESSAGE = "An unexpected error occurred";

    @ExceptionHandler({KnowledgeBaseNotFound.class, ConversationNotFound.class})
    ResponseEntity<Object> handleNotFound(final RuntimeException exception) {
        return respond(HttpStatus.NOT_FOUND, exception.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<Object> handleBadRequest(final IllegalArgumentException exception) {
        return respond(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Object> handleUnexpected(final Exception exception) {
        LOGGER.error("Unexpected error while handling request", exception);
        return respond(HttpStatus.INTERNAL_SERVER_ERROR, UNEXPECTED_ERROR_MESSAGE);
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(final Exception exception, final Object body,
                                                             final HttpHeaders headers,
                                                             final HttpStatusCode statusCode,
                                                             final WebRequest request) {
        final HttpStatus status = HttpStatus.resolve(statusCode.value());
        final String reason = status != null ? status.getReasonPhrase() : "Error";

        final String message;
        if (statusCode.is5xxServerError()) {
            LOGGER.error("Request failed | status={}", statusCode.value(), exception);
            message = UNEXPECTED_ERROR_MESSAGE;
        } else if (exception instanceof org.springframework.web.ErrorResponse framework
                && framework.getBody().getDetail() != null) {
            message = framework.getBody().getDetail();
        } else {
            message = reason;
        }

        return ResponseEntity.status(statusCode).headers(headers)
                .body(new ErrorResponse(statusCode.value(), reason, message));
    }

    private static ResponseEntity<Object> respond(final HttpStatus status, final String message) {
        return ResponseEntity.status(status)
                .body(new ErrorResponse(status.value(), status.getReasonPhrase(), message));
    }
}
