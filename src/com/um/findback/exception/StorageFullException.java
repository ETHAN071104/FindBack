package com.um.findback.exception;

/**
 * Checked exception thrown when a fixed-size plain array reaches its maximum capacity
 * and cannot accept additional elements.
 */
public class StorageFullException extends Exception {

    private static final long serialVersionUID = 1L;

    /**
     * Constructs a new StorageFullException with the specified detail message.
     *
     * @param message the detail message explaining which storage capacity was exceeded
     */
    public StorageFullException(String message) {
        super(message);
    }

    /**
     * Constructs a new StorageFullException with the specified detail message and cause.
     *
     * @param message the detail message explaining which storage capacity was exceeded
     * @param cause   the underlying cause of this exception
     */
    public StorageFullException(String message, Throwable cause) {
        super(message, cause);
    }
}
