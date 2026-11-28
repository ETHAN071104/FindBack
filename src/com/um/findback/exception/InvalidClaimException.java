package com.um.findback.exception;

/**
 * Checked exception thrown when a claim violates UM FindBack business rules, such as
 * claiming one's own item, claiming an inactive/removed/recovered item, submitting a
 * duplicate claim, attempting handover before meeting confirmation, or entering an
 * invalid 6-digit handover code.
 */
public class InvalidClaimException extends Exception {

    private static final long serialVersionUID = 1L;

    /**
     * Constructs a new InvalidClaimException with the specified detail message.
     *
     * @param message the detail message describing the claim rule violation
     */
    public InvalidClaimException(String message) {
        super(message);
    }

    /**
     * Constructs a new InvalidClaimException with the specified detail message and cause.
     *
     * @param message the detail message describing the claim rule violation
     * @param cause   the underlying cause of this exception
     */
    public InvalidClaimException(String message, Throwable cause) {
        super(message, cause);
    }
}
