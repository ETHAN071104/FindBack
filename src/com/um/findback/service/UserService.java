package com.um.findback.service;

import com.um.findback.exception.InvalidInputException;
import com.um.findback.exception.ItemNotFoundException;
import com.um.findback.exception.StorageFullException;
import com.um.findback.model.Admin;
import com.um.findback.model.Student;
import com.um.findback.model.User;

/**
 * Plain-array storage service managing UM FindBack {@link User} accounts
 * (both {@link Student} and {@link Admin} instances).
 */
public class UserService {

    /** Maximum number of users stored in memory. */
    public static final int MAX_USERS = 100;

    private User[] users = new User[MAX_USERS];
    private int userCount = 0;

    /**
     * Adds a user to storage after validating non-null input, duplicate IDs, and array capacity.
     *
     * @param user the user to register
     * @throws StorageFullException  if user storage has reached {@link #MAX_USERS}
     * @throws InvalidInputException if {@code user} is null or a user with the same ID already exists
     */
    public void addUser(User user) throws StorageFullException, InvalidInputException {
        if (user == null) {
            throw new InvalidInputException("User must not be null.");
        }
        if (existsById(user.getUserId())) {
            throw new InvalidInputException("Duplicate user ID: '" + user.getUserId() + "' already exists.");
        }
        if (userCount >= users.length) {
            throw new StorageFullException("User storage is full (maximum capacity " + users.length + " reached).");
        }
        users[userCount++] = user;
    }

    /**
     * Finds a registered user by their unique user ID.
     *
     * @param userId the user ID to look up
     * @return matching {@link User}
     * @throws ItemNotFoundException if no user matches {@code userId}
     */
    public User findById(String userId) throws ItemNotFoundException {
        if (userId != null && !userId.trim().isEmpty()) {
            String target = userId.trim();
            for (int i = 0; i < userCount; i++) {
                if (users[i].getUserId().equals(target)) {
                    return users[i];
                }
            }
        }
        throw new ItemNotFoundException("User not found with ID '" + userId + "'.");
    }

    /**
     * Checks whether a user with the specified ID exists (case-insensitive).
     *
     * @param userId user ID to check
     * @return {@code true} if a matching user exists, {@code false} otherwise
     */
    public boolean existsById(String userId) {
        if (userId == null || userId.trim().isEmpty()) {
            return false;
        }
        String target = userId.trim();
        for (int i = 0; i < userCount; i++) {
            if (users[i].getUserId().equalsIgnoreCase(target)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns a tightly sized plain array copy of all registered users.
     *
     * @return plain {@code User[]} of length {@code userCount}
     */
    public User[] getAllUsers() {
        User[] result = new User[userCount];
        for (int i = 0; i < userCount; i++) {
            result[i] = users[i];
        }
        return result;
    }

    /**
     * Returns the current number of stored users.
     *
     * @return user count
     */
    public int getUserCount() {
        return userCount;
    }

    /**
     * Seeds the default Universiti Malaya sample student and admin accounts.
     * Safely skips any account whose ID is already present.
     *
     * @throws StorageFullException  if user storage reaches capacity during seeding
     * @throws InvalidInputException if any seeded user fails validation
     */
    public void seedDefaultUsers() throws StorageFullException, InvalidInputException {
        User[] defaults = {
            new Student("A", "Aisyah"),
            new Student("B", "Wei Jie"),
            new Student("D", "Daniel"),
            new Student("P", "Priya"),
            new Student("H", "Hafiz"),
            new Student("M", "Mei Ling"),
            new Admin("admin", "Campus Admin")
        };
        for (int i = 0; i < defaults.length; i++) {
            if (!existsById(defaults[i].getUserId())) {
                addUser(defaults[i]);
            }
        }
    }
}
