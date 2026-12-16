package io.github.hirannor.hexadocs.application.document.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FailureMessagesTest {

    @Test
    void usesTheExceptionMessageWhenPresent() {
        assertEquals("OCR failed", FailureMessages.of(new IllegalStateException("OCR failed")));
    }

    @Test
    void fallsBackToTheClassNameWhenTheMessageIsNull() {
        assertEquals("java.lang.NullPointerException", FailureMessages.of(new NullPointerException()));
    }

    @Test
    void fallsBackToTheClassNameWhenTheMessageIsBlank() {
        assertEquals("java.lang.IllegalStateException", FailureMessages.of(new IllegalStateException("  ")));
    }
}
