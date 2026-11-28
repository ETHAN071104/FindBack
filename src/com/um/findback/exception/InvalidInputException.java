package com.um.findback.exception;

/**
 * Checked exception thrown when required input fields are null or blank,
 * dates or formats are invalid, or state/status transitions are illegal.
 */
public class InvalidInputException extends Exception {

    private static final long serialVersionUID = 1L;

    /**
     * Constructs a new InvalidInputException with the specified detail message.
     *
     * @param message the detail message explaining the validation failure
     */
    public InvalidInputException(String message) {
        super(message);
    }

    /**
     * Constructs a new InvalidInputException with the specified detail message and cause.
     *
     * @param message the detail message explaining the validation failure
     * @param cause   the underlying cause of this exception
     */
    public InvalidInputException(String message, Throwable cause) {
        super(message, cause);
    }
}
