package com.um.findback.model;

import com.um.findback.exception.InvalidInputException;
import com.um.findback.exception.StorageFullException;

/**
 * In-memory candidate match result produced by the UM FindBack Recovery Radar,
 * pairing a Lost item report with a Found item report alongside an explainable
 * score and up to 5 scoring factor reasons.
 */
public class Match {

    /** Maximum number of scoring factor reasons (category, colour, location, date, brand). */
    public static final int MAX_REASONS = 5;

    /** Minimum score percentage required for a "High match" label. */
    public static final int HIGH_MATCH_THRESHOLD = 75;
    /** Minimum score percentage required for a "Possible match" label. */
    public static final int POSSIBLE_MATCH_THRESHOLD = 50;

    /** Label for scores >= 75%. */
    public static final String LABEL_HIGH_MATCH = "High match";
    /** Label for scores between 50% and 74% inclusive. */
    public static final String LABEL_POSSIBLE_MATCH = "Possible match";
    /** Label for scores below 50%. */
    public static final String LABEL_LOW_MATCH = "Low match";

    private String lostItemId;
    private String foundItemId;
    private int scorePercent;
    private String matchLabel;
    private String[] reasons;
    private int reasonCount;

    /**
     * Constructs a new Match candidate result and automatically derives its match label.
     *
     * @param lostItemId   ID of the Lost item report (must not be null or blank)
     * @param foundItemId  ID of the Found item report (must not be null or blank)
     * @param scorePercent similarity score from 0 to 100 inclusive
     * @throws InvalidInputException if either ID is blank or {@code scorePercent} is outside 0..100
     */
    public Match(String lostItemId, String foundItemId, int scorePercent) throws InvalidInputException {
        this.lostItemId = User.requireNonBlank(lostItemId, "Lost item ID");
        this.foundItemId = User.requireNonBlank(foundItemId, "Found item ID");
        if (scorePercent < 0 || scorePercent > 100) {
            throw new InvalidInputException("Match scorePercent must be between 0 and 100, got: " + scorePercent + ".");
        }
        this.scorePercent = scorePercent;
        this.matchLabel = computeMatchLabel(scorePercent);
        this.reasons = new String[MAX_REASONS];
        this.reasonCount = 0;
    }

    private static String computeMatchLabel(int scorePercent) {
        if (scorePercent >= HIGH_MATCH_THRESHOLD) {
            return LABEL_HIGH_MATCH;
        }
        if (scorePercent >= POSSIBLE_MATCH_THRESHOLD) {
            return LABEL_POSSIBLE_MATCH;
        }
        return LABEL_LOW_MATCH;
    }

    /**
     * Adds an explainable scoring factor reason to this match result.
     *
     * @param reason human-readable scoring breakdown string (must not be null or blank)
     * @throws InvalidInputException if reason is null or blank
     * @throws StorageFullException  if {@link #MAX_REASONS} capacity is reached
     */
    public void addReason(String reason) throws InvalidInputException, StorageFullException {
        String trimmed = User.requireNonBlank(reason, "Match reason");
        if (reasonCount >= MAX_REASONS) {
            throw new StorageFullException("Cannot add match reason '" + trimmed + "': maximum capacity (" + MAX_REASONS + ") reached.");
        }
        reasons[reasonCount++] = trimmed;
    }

    /**
     * Returns the Lost item report ID.
     *
     * @return the lost item ID
     */
    public String getLostItemId() {
        return lostItemId;
    }

    /**
     * Returns the Found item report ID.
     *
     * @return the found item ID
     */
    public String getFoundItemId() {
        return foundItemId;
    }

    /**
     * Returns the similarity score percentage (0 to 100).
     *
     * @return score percentage
     */
    public int getScorePercent() {
        return scorePercent;
    }

    /**
     * Returns the human-readable match tier label
     * ({@code "High match"} for {@code >= 75}, {@code "Possible match"} for {@code 50..74}).
     *
     * @return match label string
     */
    public String getMatchLabel() {
        return matchLabel;
    }

    /**
     * Returns a defensive plain-array copy of all recorded scoring reasons.
     *
     * @return plain {@code String[]} containing the active reasons
     */
    public String[] getReasons() {
        String[] copy = new String[reasonCount];
        for (int i = 0; i < reasonCount; i++) {
            copy[i] = reasons[i];
        }
        return copy;
    }

    /**
     * Returns the number of recorded scoring reasons.
     *
     * @return reason count
     */
    public int getReasonCount() {
        return reasonCount;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        sb.append("Match{lostItemId='").append(lostItemId)
                .append("', foundItemId='").append(foundItemId)
                .append("', score=").append(scorePercent).append("% (").append(matchLabel).append(")")
                .append(", reasons=[");
        for (int i = 0; i < reasonCount; i++) {
            if (i > 0) {
                sb.append("; ");
            }
            sb.append(reasons[i]);
        }
        sb.append("]}");
        return sb.toString();
    }
}
