package io.github.hirannor.hexadocs.application.document.service;

/**
 * Derives the message recorded on a failed ingestion job from the exception that failed a pipeline stage.
 */
public final class FailureMessages {

    private FailureMessages() {
    }

    /**
     * @return the exception's message, or its class name when the message is null or blank
     */
    public static String of(final Throwable failure) {
        final String message = failure.getMessage();

        return message == null || message.isBlank() ? failure.getClass().getName() : message;
    }
}
