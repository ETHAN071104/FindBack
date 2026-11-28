package com.um.findback.model;

import com.um.findback.exception.InvalidInputException;

/**
 * Represents a campus administrator with elevated moderation permissions
 * to verify ownership claims and take down inappropriate or invalid reports.
 */
public class Admin extends User {

    /**
     * Constructs a new Admin user after validating required identity fields.
     *
     * @param userId unique administrator identifier (must not be null or blank)
     * @param name   administrator display name (must not be null or blank)
     * @throws InvalidInputException if userId or name is null or blank
     */
    public Admin(String userId, String name) throws InvalidInputException {
        super(userId, name);
    }

    @Override
    public String getRole() {
        return "ADMIN";
    }

    @Override
    public boolean canModerateClaims() {
        return true;
    }

    @Override
    public boolean canTakeDownReports() {
        return true;
    }

    @Override
    public String toFileRecord() {
        return sanitize(userId) + "|" + sanitize(name);
    }

    @Override
    public String toString() {
        return "Admin{userId='" + userId + "', name='" + name + "'}";
    }
}
