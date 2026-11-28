package com.um.findback.model;

import com.um.findback.exception.InvalidClaimException;
import com.um.findback.exception.InvalidInputException;
import com.um.findback.exception.StorageFullException;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;

/**
 * Concrete domain model representing an ownership verification claim and
 * handover coordination workflow between a claimant and a finder.
 */
public class Claim {

    /** Status constant for a claim awaiting administrator review. */
    public static final String STATUS_PENDING = "PENDING";
    /** Status constant for an admin-approved claim ready for handover coordination. */
    public static final String STATUS_APPROVED = "APPROVED";
    /** Status constant for a claim rejected by an administrator. */
    public static final String STATUS_REJECTED = "REJECTED";
    /** Status constant for a claim whose physical handover has been verified and completed. */
    public static final String STATUS_COMPLETED = "COMPLETED";

    /** Maximum number of identifying marks stored per claim. */
    public static final int MAX_MARKS = 6;

    private String id;
    private String foundId;
    private String lostId;
    private String claimantId;

    private String[] marks;
    private int markCount;
    private boolean noMarks;

    private String evidenceText;
    private String proofPhotoPath;

    private String status;
    private String rejectReason;
    private String rejectNote;

    private String handoverCode;

    private String proposalLocation;
    private String proposalDate;
    private String proposalTime;
    private String proposalBy;
    private boolean proposalConfirmed;

    private String collectedLocation;
    private String thanksMessage;

    private long createdAt;
    private long approvedAt;
    private long completedAt;
    private long lastActivityAt;

    /**
     * Constructs a new PENDING Claim with the current epoch timestamp.
     *
     * @param id             unique claim ID (e.g., {@code "C1"})
     * @param foundId        Found {@link Item} ID being claimed
     * @param lostId         optional Lost {@link Item} ID if claimed via Radar match (null/blank becomes {@code ""})
     * @param claimantId     Student ID submitting the claim
     * @param noMarks        {@code true} if the claimant declared no unique marks
     * @param evidenceText   claimant's private ownership description (must not be null or blank)
     * @param proofPhotoPath optional path to a proof photo (null/blank becomes {@code ""})
     * @throws InvalidInputException if any required field is null or blank
     */
    public Claim(String id, String foundId, String lostId, String claimantId,
                 boolean noMarks, String evidenceText, String proofPhotoPath) throws InvalidInputException {
        this(id, foundId, lostId, claimantId, noMarks, evidenceText, proofPhotoPath, System.currentTimeMillis());
    }

    /**
     * Constructs a new PENDING Claim with an explicit creation timestamp.
     *
     * @param id             unique claim ID
     * @param foundId        Found {@link Item} ID being claimed
     * @param lostId         optional Lost {@link Item} ID
     * @param claimantId     Student ID submitting the claim
     * @param noMarks        {@code true} if the claimant declared no unique marks
     * @param evidenceText   claimant's private ownership description
     * @param proofPhotoPath optional path to a proof photo
     * @param createdAt      creation timestamp in epoch milliseconds
     * @throws InvalidInputException if any required field is invalid or timestamp is negative
     */
    public Claim(String id, String foundId, String lostId, String claimantId,
                 boolean noMarks, String evidenceText, String proofPhotoPath,
                 long createdAt) throws InvalidInputException {
        this.id = User.requireNonBlank(id, "Claim ID");
        this.foundId = User.requireNonBlank(foundId, "Found item ID");
        this.lostId = normalizeOptional(lostId);
        this.claimantId = User.requireNonBlank(claimantId, "Claimant ID");

        this.marks = new String[MAX_MARKS];
        this.markCount = 0;
        this.noMarks = noMarks;

        this.evidenceText = User.requireNonBlank(evidenceText, "Ownership evidence");
        this.proofPhotoPath = normalizeOptional(proofPhotoPath);

        this.status = STATUS_PENDING;
        this.rejectReason = "";
        this.rejectNote = "";
        this.handoverCode = "";

        this.proposalLocation = "";
        this.proposalDate = "";
        this.proposalTime = "";
        this.proposalBy = "";
        this.proposalConfirmed = false;

        this.collectedLocation = "";
        this.thanksMessage = "";

        if (createdAt < 0) {
            throw new InvalidInputException("Created timestamp must not be negative.");
        }
        this.createdAt = createdAt;
        this.approvedAt = 0L;
        this.completedAt = 0L;
        this.lastActivityAt = createdAt;
    }

    private static String normalizeOptional(String value) {
        return value == null ? "" : value.trim();
    }

    /**
     * Adds an identifying mark (e.g., {@code "Sticker"}, {@code "Name or initials"},
     * {@code "Scratch or damage"}) to this claim.
     *
     * @param mark identifying mark label (must not be null or blank)
     * @throws InvalidInputException if mark is null/blank or if {@code noMarks} is true
     * @throws StorageFullException  if {@link #MAX_MARKS} capacity is reached
     */
    public void addMark(String mark) throws InvalidInputException, StorageFullException {
        if (noMarks) {
            throw new InvalidInputException("Cannot add identifying marks when noMarks is true.");
        }
        String trimmed = User.requireNonBlank(mark, "Identifying mark");
        for (int i = 0; i < markCount; i++) {
            if (marks[i].equalsIgnoreCase(trimmed)) {
                return;
            }
        }
        if (markCount >= MAX_MARKS) {
            throw new StorageFullException("Cannot add mark '" + trimmed + "': maximum capacity (" + MAX_MARKS + ") reached.");
        }
        marks[markCount++] = trimmed;
        this.lastActivityAt = System.currentTimeMillis();
    }

    /**
     * Generates a random 6-digit numeric handover code using {@link Math#random()}.
     *
     * @return a 6-digit numeric string between {@code "100000"} and {@code "999999"}
     */
    public static String generateHandoverCode() {
        int code = 100000 + (int) (Math.random() * 900000);
        return String.valueOf(code);
    }

    /**
     * Checks whether the provided string is a valid 6-digit numeric handover code.
     *
     * @param code candidate handover code
     * @return {@code true} if exactly 6 ASCII digits, {@code false} otherwise
     */
    public static boolean isValidHandoverCode(String code) {
        if (code == null || code.length() != 6) {
            return false;
        }
        for (int i = 0; i < 6; i++) {
            char ch = code.charAt(i);
            if (ch < '0' || ch > '9') {
                return false;
            }
        }
        return true;
    }

    /**
     * Approves a PENDING claim and assigns its 6-digit handover verification code.
     *
     * @param handoverCode 6-digit numeric handover code
     * @throws InvalidInputException if the claim is not PENDING or the code format is invalid
     */
    public void approve(String handoverCode) throws InvalidInputException {
        if (!STATUS_PENDING.equals(this.status)) {
            throw new InvalidInputException("Illegal claim status transition from " + this.status + " to " + STATUS_APPROVED + ".");
        }
        if (!isValidHandoverCode(handoverCode)) {
            throw new InvalidInputException("Handover code must be a 6-digit numeric string, got: '" + handoverCode + "'.");
        }
        long now = System.currentTimeMillis();
        this.status = STATUS_APPROVED;
        this.handoverCode = handoverCode;
        this.rejectReason = "";
        this.rejectNote = "";
        this.approvedAt = now;
        this.lastActivityAt = now;
    }

    /**
     * Rejects a PENDING claim with a mandatory reason and optional moderator note.
     *
     * @param rejectReason primary rejection reason (must not be null or blank)
     * @param rejectNote   optional moderator note
     * @throws InvalidInputException if the claim is not PENDING or {@code rejectReason} is blank
     */
    public void reject(String rejectReason, String rejectNote) throws InvalidInputException {
        if (!STATUS_PENDING.equals(this.status)) {
            throw new InvalidInputException("Illegal claim status transition from " + this.status + " to " + STATUS_REJECTED + ".");
        }
        this.rejectReason = User.requireNonBlank(rejectReason, "Reject reason");
        this.rejectNote = normalizeOptional(rejectNote);
        this.status = STATUS_REJECTED;
        this.lastActivityAt = System.currentTimeMillis();
    }

    /**
     * Force-rejects a PENDING or APPROVED claim (used when the referenced item report is
     * deleted or taken down by a campus moderator).
     *
     * @param rejectReason primary closure reason (must not be null or blank)
     * @param rejectNote   optional moderator or system note
     * @throws InvalidInputException if the claim is already COMPLETED/REJECTED or {@code rejectReason} is blank
     */
    public void forceReject(String rejectReason, String rejectNote) throws InvalidInputException {
        if (!STATUS_PENDING.equals(this.status) && !STATUS_APPROVED.equals(this.status)) {
            throw new InvalidInputException("Cannot force-reject claim '" + id + "' with terminal status " + this.status + ".");
        }
        this.rejectReason = User.requireNonBlank(rejectReason, "Reject reason");
        this.rejectNote = normalizeOptional(rejectNote);
        this.status = STATUS_REJECTED;
        this.handoverCode = "";
        this.proposalConfirmed = false;
        this.lastActivityAt = System.currentTimeMillis();
    }

    /**
     * Proposes or reschedules a campus handover meeting for an APPROVED claim.
     * Resets {@code proposalConfirmed} to {@code false} until the other party accepts.
     *
     * @param location   meeting spot identifier (e.g., {@code "dtc"}, {@code "library-entrance"}, {@code "fsktm"}, {@code "student-centre"})
     * @param date       meeting date in ISO format {@code "YYYY-MM-DD"}
     * @param time       meeting time in 24-hour format {@code "HH:mm"}
     * @param proposedBy user ID of the party proposing the meeting
     * @throws InvalidInputException if any argument or date/time format is invalid
     * @throws InvalidClaimException if the claim is not in {@link #STATUS_APPROVED} state
     */
    public void proposeMeeting(String location, String date, String time, String proposedBy)
            throws InvalidInputException, InvalidClaimException {
        if (!STATUS_APPROVED.equals(this.status)) {
            throw new InvalidClaimException("Cannot propose a handover meeting for claim '" + id + "' with status " + status + ".");
        }
        String validLocation = User.requireNonBlank(location, "Proposal location");
        String validProposer = User.requireNonBlank(proposedBy, "Proposal author");

        String trimmedDate = User.requireNonBlank(date, "Proposal date");
        try {
            LocalDate.parse(trimmedDate);
        } catch (DateTimeParseException e) {
            throw new InvalidInputException("Proposal date must be ISO YYYY-MM-DD: '" + trimmedDate + "'.", e);
        }

        String trimmedTime = User.requireNonBlank(time, "Proposal time");
        if (trimmedTime.length() != 5 || trimmedTime.charAt(2) != ':') {
            throw new InvalidInputException("Proposal time must be in HH:mm format: '" + trimmedTime + "'.");
        }
        try {
            LocalTime.parse(trimmedTime);
        } catch (DateTimeParseException e) {
            throw new InvalidInputException("Proposal time must be a valid 24-hour HH:mm time: '" + trimmedTime + "'.", e);
        }

        this.proposalLocation = validLocation;
        this.proposalDate = trimmedDate;
        this.proposalTime = trimmedTime;
        this.proposalBy = validProposer;
        this.proposalConfirmed = false;
        this.lastActivityAt = System.currentTimeMillis();
    }

    /**
     * Confirms an active handover meeting proposal by the counterparty.
     *
     * @param confirmingUserId user ID of the party confirming the proposal
     * @throws InvalidInputException if {@code confirmingUserId} is null or blank
     * @throws InvalidClaimException if the claim is not approved, has no proposal, or the proposer attempts to self-confirm
     */
    public void confirmMeeting(String confirmingUserId) throws InvalidInputException, InvalidClaimException {
        String validUser = User.requireNonBlank(confirmingUserId, "Confirming user ID");
        if (!STATUS_APPROVED.equals(this.status)) {
            throw new InvalidClaimException("Cannot confirm meeting for claim '" + id + "' with status " + status + ".");
        }
        if (this.proposalLocation.isEmpty() || this.proposalDate.isEmpty() || this.proposalTime.isEmpty()) {
            throw new InvalidClaimException("No handover meeting proposal exists yet for claim '" + id + "'.");
        }
        if (validUser.equals(this.proposalBy)) {
            throw new InvalidClaimException("User '" + validUser + "' cannot confirm their own meeting proposal.");
        }
        this.proposalConfirmed = true;
        this.lastActivityAt = System.currentTimeMillis();
    }

    /**
     * Completes physical handover after verifying meeting confirmation and the 6-digit handover code.
     *
     * @param enteredCode       6-digit handover code entered by the finder
     * @param collectedLocation campus location where the item was collected
     * @throws InvalidInputException if {@code collectedLocation} is null or blank
     * @throws InvalidClaimException if the claim is not APPROVED, meeting is not confirmed, or the handover code does not match
     */
    public void completeHandover(String enteredCode, String collectedLocation)
            throws InvalidInputException, InvalidClaimException {
        if (!STATUS_APPROVED.equals(this.status)) {
            throw new InvalidClaimException("Cannot complete handover for claim '" + id + "' with status " + status + ".");
        }
        if (!this.proposalConfirmed) {
            throw new InvalidClaimException("Cannot complete handover for claim '" + id + "' before meeting confirmation.");
        }
        if (!isValidHandoverCode(enteredCode) || !this.handoverCode.equals(enteredCode)) {
            throw new InvalidClaimException("Invalid 6-digit handover code provided for claim '" + id + "'.");
        }
        String validLocation = User.requireNonBlank(collectedLocation, "Collected location");

        long now = System.currentTimeMillis();
        this.status = STATUS_COMPLETED;
        this.collectedLocation = validLocation;
        this.completedAt = now;
        this.lastActivityAt = now;
    }

    /**
     * Records an optional thank-you message from the owner to the finder after completion.
     *
     * @param thanksMessage thank-you note text
     * @throws InvalidClaimException if the claim is not yet {@link #STATUS_COMPLETED}
     */
    public void setThanksMessage(String thanksMessage) throws InvalidClaimException {
        if (!STATUS_COMPLETED.equals(this.status)) {
            throw new InvalidClaimException("Thank-you message can only be added after claim '" + id + "' is COMPLETED.");
        }
        this.thanksMessage = normalizeOptional(thanksMessage);
        this.lastActivityAt = System.currentTimeMillis();
    }

    /**
     * Restores persisted workflow state and exact timestamps when deserializing a claim
     * from file storage during application restart recovery.
     *
     * @param status            persisted status ({@code PENDING}, {@code APPROVED}, {@code REJECTED}, {@code COMPLETED})
     * @param rejectReason      persisted rejection reason (may be empty)
     * @param rejectNote        persisted rejection note (may be empty)
     * @param handoverCode      persisted 6-digit handover code (empty unless approved/completed)
     * @param proposalLocation  persisted handover meeting location (may be empty)
     * @param proposalDate      persisted handover meeting date (may be empty)
     * @param proposalTime      persisted handover meeting time (may be empty)
     * @param proposalBy        persisted user ID of meeting proposer (may be empty)
     * @param proposalConfirmed persisted confirmation flag
     * @param collectedLocation persisted collection location (may be empty)
     * @param thanksMessage     persisted thank-you message (may be empty)
     * @param approvedAt        persisted approval epoch timestamp (0 if not approved)
     * @param completedAt       persisted completion epoch timestamp (0 if not completed)
     * @param lastActivityAt    persisted last activity epoch timestamp
     * @throws InvalidInputException if status is unknown, handover code is malformed, or timestamps are negative
     */
    public void restorePersistedState(
            String status,
            String rejectReason,
            String rejectNote,
            String handoverCode,
            String proposalLocation,
            String proposalDate,
            String proposalTime,
            String proposalBy,
            boolean proposalConfirmed,
            String collectedLocation,
            String thanksMessage,
            long approvedAt,
            long completedAt,
            long lastActivityAt
    ) throws InvalidInputException {
        String normalizedStatus = User.requireNonBlank(status, "Claim status").toUpperCase();
        if (!STATUS_PENDING.equals(normalizedStatus)
                && !STATUS_APPROVED.equals(normalizedStatus)
                && !STATUS_REJECTED.equals(normalizedStatus)
                && !STATUS_COMPLETED.equals(normalizedStatus)) {
            throw new InvalidInputException("Invalid persisted claim status: '" + status + "'.");
        }
        String normalizedCode = normalizeOptional(handoverCode);
        if (!normalizedCode.isEmpty() && !isValidHandoverCode(normalizedCode)) {
            throw new InvalidInputException("Invalid persisted handover code: '" + normalizedCode + "'.");
        }
        if (approvedAt < 0 || completedAt < 0 || lastActivityAt < 0) {
            throw new InvalidInputException("Persisted claim timestamps must not be negative.");
        }

        this.status = normalizedStatus;
        this.rejectReason = normalizeOptional(rejectReason);
        this.rejectNote = normalizeOptional(rejectNote);
        this.handoverCode = normalizedCode;
        this.proposalLocation = normalizeOptional(proposalLocation);
        this.proposalDate = normalizeOptional(proposalDate);
        this.proposalTime = normalizeOptional(proposalTime);
        this.proposalBy = normalizeOptional(proposalBy);
        this.proposalConfirmed = proposalConfirmed;
        this.collectedLocation = normalizeOptional(collectedLocation);
        this.thanksMessage = normalizeOptional(thanksMessage);
        this.approvedAt = approvedAt;
        this.completedAt = completedAt;
        this.lastActivityAt = lastActivityAt;
    }

    /**
     * Serializes all claim fields into a single pipe-delimited record for Phase 3 File I/O.
     * Format (23 columns):
     * {@code id|foundId|lostId|claimantId|marks|noMarks|evidenceText|proofPhotoPath|status|rejectReason|rejectNote|handoverCode|proposalLocation|proposalDate|proposalTime|proposalBy|proposalConfirmed|collectedLocation|thanksMessage|createdAt|approvedAt|completedAt|lastActivityAt}
     *
     * @return pipe-delimited file record string
     */
    public String toFileRecord() {
        StringBuilder sb = new StringBuilder();
        sb.append(User.sanitize(id)).append('|');
        sb.append(User.sanitize(foundId)).append('|');
        sb.append(User.sanitize(lostId)).append('|');
        sb.append(User.sanitize(claimantId)).append('|');
        sb.append(User.joinArray(marks, markCount)).append('|');
        sb.append(noMarks).append('|');
        sb.append(User.sanitize(evidenceText)).append('|');
        sb.append(User.sanitize(proofPhotoPath)).append('|');
        sb.append(User.sanitize(status)).append('|');
        sb.append(User.sanitize(rejectReason)).append('|');
        sb.append(User.sanitize(rejectNote)).append('|');
        sb.append(User.sanitize(handoverCode)).append('|');
        sb.append(User.sanitize(proposalLocation)).append('|');
        sb.append(User.sanitize(proposalDate)).append('|');
        sb.append(User.sanitize(proposalTime)).append('|');
        sb.append(User.sanitize(proposalBy)).append('|');
        sb.append(proposalConfirmed).append('|');
        sb.append(User.sanitize(collectedLocation)).append('|');
        sb.append(User.sanitize(thanksMessage)).append('|');
        sb.append(createdAt).append('|');
        sb.append(approvedAt).append('|');
        sb.append(completedAt).append('|');
        sb.append(lastActivityAt);
        return sb.toString();
    }

    // --- Getters ---

    public String getId() {
        return id;
    }

    public String getFoundId() {
        return foundId;
    }

    public String getLostId() {
        return lostId;
    }

    public String getClaimantId() {
        return claimantId;
    }

    public String[] getMarks() {
        String[] copy = new String[markCount];
        for (int i = 0; i < markCount; i++) {
            copy[i] = marks[i];
        }
        return copy;
    }

    public int getMarkCount() {
        return markCount;
    }

    public boolean isNoMarks() {
        return noMarks;
    }

    public String getEvidenceText() {
        return evidenceText;
    }

    public String getProofPhotoPath() {
        return proofPhotoPath;
    }

    public String getStatus() {
        return status;
    }

    public String getRejectReason() {
        return rejectReason;
    }

    public String getRejectNote() {
        return rejectNote;
    }

    public String getHandoverCode() {
        return handoverCode;
    }

    public String getProposalLocation() {
        return proposalLocation;
    }

    public String getProposalDate() {
        return proposalDate;
    }

    public String getProposalTime() {
        return proposalTime;
    }

    public String getProposalBy() {
        return proposalBy;
    }

    public boolean isProposalConfirmed() {
        return proposalConfirmed;
    }

    public String getCollectedLocation() {
        return collectedLocation;
    }

    public String getThanksMessage() {
        return thanksMessage;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public long getApprovedAt() {
        return approvedAt;
    }

    public long getCompletedAt() {
        return completedAt;
    }

    public long getLastActivityAt() {
        return lastActivityAt;
    }

    @Override
    public String toString() {
        return "Claim{id='" + id + "', foundId='" + foundId + "', lostId='" + lostId
                + "', claimantId='" + claimantId + "', status='" + status
                + "', handoverCode='" + handoverCode + "', proposalConfirmed=" + proposalConfirmed + "}";
    }
}
