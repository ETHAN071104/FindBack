package com.um.findback.exception;

/**
 * Checked exception thrown when the AI vision or matching assistant encounters an error,
 * such as a missing API key, network failure, image analysis error, or unparseable response.
 */
public class AIServiceException extends Exception {

    private static final long serialVersionUID = 1L;

    /**
     * Constructs a new AIServiceException with the specified detail message.
     *
     * @param message the detail message describing the AI service error
     */
    public AIServiceException(String message) {
        super(message);
    }

    /**
     * Constructs a new AIServiceException with the specified detail message and cause.
     *
     * @param message the detail message describing the AI service error
     * @param cause   the underlying cause of this exception
     */
    public AIServiceException(String message, Throwable cause) {
        super(message, cause);
    }
}
