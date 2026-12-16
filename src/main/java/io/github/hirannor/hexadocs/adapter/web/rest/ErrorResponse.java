package io.github.hirannor.hexadocs.adapter.web.rest;

/**
 * Error body returned by every REST endpoint. Never carries stack traces or internal details.
 */
record ErrorResponse(int status, String error, String message) {
}
