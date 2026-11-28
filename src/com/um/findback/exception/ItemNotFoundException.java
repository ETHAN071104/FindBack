package com.um.findback.exception;

/**
 * Checked exception thrown when a queried lost/found report ID or claim ID
 * does not exist in storage.
 */
public class ItemNotFoundException extends Exception {

    private static final long serialVersionUID = 1L;

    /**
     * Constructs a new ItemNotFoundException with the specified detail message.
     *
     * @param message the detail message identifying the missing item or claim
     */
    public ItemNotFoundException(String message) {
        super(message);
    }

    /**
     * Constructs a new ItemNotFoundException with the specified detail message and cause.
     *
     * @param message the detail message identifying the missing item or claim
     * @param cause   the underlying cause of this exception
     */
    public ItemNotFoundException(String message, Throwable cause) {
        super(message, cause);
    }
}
