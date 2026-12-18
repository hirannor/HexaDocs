package io.github.hirannor.hexadocs.adapter.web.rest;

/**
 * Gives tests of controllers in sub-packages the package-private {@link RestExceptionHandler}, so that their error
 * responses are the real ones.
 */
public final class RestExceptionHandlerAccess {

    public Object handler() {
        return new RestExceptionHandler();
    }
}
