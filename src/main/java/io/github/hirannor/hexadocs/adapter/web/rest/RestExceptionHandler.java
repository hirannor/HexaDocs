package io.github.hirannor.hexadocs.adapter.web.rest;

import io.github.hirannor.hexadocs.domain.conversation.ConversationNotFound;
import io.github.hirannor.hexadocs.domain.document.UnsupportedDocumentMediaType;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseNotFound;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptNotFound;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptReviewConflict;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Maps exceptions to RFC 9457 problem details. Spring MVC's own exceptions (405, 413, missing parameters, ...)
 * keep the status and headers the framework gives them.
 */
@RestControllerAdvice
class RestExceptionHandler extends ResponseEntityExceptionHandler {
    private static final Logger LOGGER = LoggerFactory.getLogger(RestExceptionHandler.class);

    static final String UNEXPECTED_ERROR_DETAIL = "An unexpected error occurred";

    @ExceptionHandler({KnowledgeBaseNotFound.class, ConversationNotFound.class, ReceiptNotFound.class})
    ProblemDetail handleNotFound(final RuntimeException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, exception.getMessage());
    }

    @ExceptionHandler(ReceiptReviewConflict.class)
    ProblemDetail handleConflict(final ReceiptReviewConflict exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
    }

    @ExceptionHandler(UnsupportedDocumentMediaType.class)
    ProblemDetail handleUnsupportedMediaType(final UnsupportedDocumentMediaType exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNSUPPORTED_MEDIA_TYPE, exception.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ProblemDetail handleBadRequest(final IllegalArgumentException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail handleUnexpected(final Exception exception) {
        LOGGER.error("Unexpected error while handling request", exception);
        return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, UNEXPECTED_ERROR_DETAIL);
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(final Exception exception, final Object body,
                                                             final HttpHeaders headers,
                                                             final HttpStatusCode statusCode,
                                                             final WebRequest request) {
        if (!statusCode.is5xxServerError()) {
            return super.handleExceptionInternal(exception, body, headers, statusCode, request);
        }

        LOGGER.error("Request failed | status={}", statusCode.value(), exception);
        return super.handleExceptionInternal(exception,
                ProblemDetail.forStatusAndDetail(statusCode, UNEXPECTED_ERROR_DETAIL), headers, statusCode, request);
    }
}
