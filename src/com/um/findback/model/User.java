package com.um.findback.model;

import com.um.findback.exception.InvalidInputException;

/**
 * Abstract base class representing a UM FindBack platform user.
 * Provides shared identity fields, polymorphic permission checks, and static
 * serialization helpers for pipe-delimited file storage.
 */
public abstract class User {

    protected String userId;
    protected String name;

    /**
     * Constructs a new User after validating required identity fields.
     *
     * @param userId unique identifier for the user (must not be null or blank)
     * @param name   display name of the user (must not be null or blank)
     * @throws InvalidInputException if userId or name is null or blank
     */
    protected User(String userId, String name) throws InvalidInputException {
        this.userId = requireNonBlank(userId, "User ID");
        this.name = requireNonBlank(name, "User name");
    }

    /**
     * Returns the role label for this user (e.g., {@code "STUDENT"} or {@code "ADMIN"}).
     *
     * @return the user's role identifier
     */
    public abstract String getRole();

    /**
     * Serializes this user into a single pipe-delimited record for file persistence.
     *
     * @return pipe-delimited string representation of this user
     */
    public abstract String toFileRecord();

    /**
     * Indicates whether this user is authorized to approve or reject ownership claims.
     * Defaults to {@code false}; overridden by {@link Admin}.
     *
     * @return {@code true} if the user can moderate claims, {@code false} otherwise
     */
    public boolean canModerateClaims() {
        return false;
    }

    /**
     * Indicates whether this user is authorized to remove or take down item reports.
     * Defaults to {@code false}; overridden by {@link Admin}.
     *
     * @return {@code true} if the user can take down reports, {@code false} otherwise
     */
    public boolean canTakeDownReports() {
        return false;
    }

    /**
     * Returns this user's unique identifier.
     *
     * @return the user ID
     */
    public String getUserId() {
        return userId;
    }

    /**
     * Updates this user's unique identifier after validation.
     *
     * @param userId the new user ID (must not be null or blank)
     * @throws InvalidInputException if userId is null or blank
     */
    public void setUserId(String userId) throws InvalidInputException {
        this.userId = requireNonBlank(userId, "User ID");
    }

    /**
     * Returns this user's display name.
     *
     * @return the user's name
     */
    public String getName() {
        return name;
    }

    /**
     * Updates this user's display name after validation.
     *
     * @param name the new display name (must not be null or blank)
     * @throws InvalidInputException if name is null or blank
     */
    public void setName(String name) throws InvalidInputException {
        this.name = requireNonBlank(name, "User name");
    }

    /**
     * Validates that a required text field is neither null nor blank and returns its trimmed value.
     *
     * @param value     the input string to validate
     * @param fieldName human-readable field name for error reporting
     * @return trimmed non-blank string
     * @throws InvalidInputException if value is null or blank
     */
    public static String requireNonBlank(String value, String fieldName) throws InvalidInputException {
        if (value == null || value.trim().isEmpty()) {
            throw new InvalidInputException(fieldName + " must not be null or blank.");
        }
        return value.trim();
    }

    /**
     * Sanitizes a string for safe storage inside a pipe-delimited ({@code |}) file record.
     * Replaces {@code |} with {@code <PIPE>} and line breaks with literal {@code \n}.
     *
     * @param value the raw string to sanitize (may be null)
     * @return sanitized non-null string safe for single-line pipe-delimited persistence
     */
    public static String sanitize(String value) {
        if (value == null) {
            return "";
        }
        String sanitized = value.replace("|", "<PIPE>");
        sanitized = sanitized.replace("\r\n", "\\n");
        sanitized = sanitized.replace("\n", "\\n");
        sanitized = sanitized.replace("\r", "\\n");
        return sanitized;
    }

    /**
     * Reverses {@link #sanitize(String)} when reading a field back from file storage.
     *
     * @param value the serialized field string (may be null)
     * @return restored original string
     */
    public static String desanitize(String value) {
        if (value == null) {
            return "";
        }
        String restored = value.replace("\\n", "\n");
        restored = restored.replace("<PIPE>", "|");
        return restored;
    }

    /**
     * Joins the active prefix of a plain {@code String[]} array using commas ({@code ,}).
     * Each element is sanitized and any internal commas are replaced with {@code <COMMA>}
     * so downstream file parsing never breaks.
     *
     * @param items plain array of strings
     * @param count number of populated elements in {@code items}
     * @return comma-separated string, or empty string if {@code items} is null or {@code count <= 0}
     */
    public static String joinArray(String[] items, int count) {
        if (items == null || count <= 0) {
            return "";
        }
        int limit = count < items.length ? count : items.length;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < limit; i++) {
            if (i > 0) {
                sb.append(',');
            }
            String element = sanitize(items[i]).replace(",", "<COMMA>");
            sb.append(element);
        }
        return sb.toString();
    }

    @Override
    public String toString() {
        return getRole() + "{userId='" + userId + "', name='" + name + "'}";
    }
}
