package com.um.findback.model;

import com.um.findback.exception.InvalidInputException;

/**
 * Represents a Universiti Malaya student user who can submit lost/found reports,
 * review recovery matches, submit ownership claims, and coordinate item handovers.
 */
public class Student extends User {

    private static final String DEFAULT_UM_DOMAIN = "@siswa.um.edu.my";

    private String email;

    /**
     * Constructs a Student with the default UM student email
     * ({@code userId.toLowerCase() + "@siswa.um.edu.my"}).
     *
     * @param userId unique student identifier (must not be null or blank)
     * @param name   student display name (must not be null or blank)
     * @throws InvalidInputException if userId or name is null or blank
     */
    public Student(String userId, String name) throws InvalidInputException {
        this(userId, name, null);
    }

    /**
     * Constructs a Student with an optional custom email address.
     * If {@code email} is null or blank, defaults to {@code userId.toLowerCase() + "@siswa.um.edu.my"}.
     * If {@code email} is provided and non-blank, it must contain {@code @}.
     *
     * @param userId unique student identifier (must not be null or blank)
     * @param name   student display name (must not be null or blank)
     * @param email  optional email address (nullable)
     * @throws InvalidInputException if userId/name is invalid or a non-blank email is malformed
     */
    public Student(String userId, String name, String email) throws InvalidInputException {
        super(userId, name);
        setEmail(email);
    }

    /**
     * Returns this student's email address.
     *
     * @return the student's email address
     */
    public String getEmail() {
        return email;
    }

    /**
     * Updates this student's email address.
     * If null or blank, falls back to {@code userId.toLowerCase() + "@siswa.um.edu.my"}.
     * Otherwise validates that the address contains a valid {@code @} separator.
     *
     * @param email the new email address (optional/nullable)
     * @throws InvalidInputException if a non-blank email does not contain a valid {@code @}
     */
    public void setEmail(String email) throws InvalidInputException {
        if (email == null || email.trim().isEmpty()) {
            this.email = userId.toLowerCase() + DEFAULT_UM_DOMAIN;
            return;
        }
        String trimmed = email.trim();
        int atIndex = trimmed.indexOf('@');
        if (atIndex <= 0 || atIndex >= trimmed.length() - 1 || trimmed.indexOf('@', atIndex + 1) != -1) {
            throw new InvalidInputException("Invalid student email address: '" + trimmed + "'. Must contain '@'.");
        }
        for (int i = 0; i < trimmed.length(); i++) {
            if (Character.isWhitespace(trimmed.charAt(i))) {
                throw new InvalidInputException("Student email address must not contain whitespace: '" + trimmed + "'.");
            }
        }
        this.email = trimmed;
    }

    @Override
    public String getRole() {
        return "STUDENT";
    }

    @Override
    public String toFileRecord() {
        return sanitize(userId) + "|" + sanitize(name) + "|" + sanitize(email);
    }

    @Override
    public String toString() {
        return "Student{userId='" + userId + "', name='" + name + "', email='" + email + "'}";
    }
}
