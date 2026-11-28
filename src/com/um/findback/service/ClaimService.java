package com.um.findback.service;

import com.um.findback.exception.InvalidClaimException;
import com.um.findback.exception.InvalidInputException;
import com.um.findback.exception.ItemNotFoundException;
import com.um.findback.exception.StorageFullException;
import com.um.findback.model.Claim;
import com.um.findback.model.Item;
import com.um.findback.model.User;
import com.um.findback.util.CampusCatalog;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/**
 * Plain-array storage and workflow service managing ownership {@link Claim} submission,
 * administrator moderation, campus meeting coordination, 6-digit handover verification,
 * and post-handover thank-you notes.
 */
public class ClaimService {

    /** Maximum number of claims stored in memory. */
    public static final int MAX_CLAIMS = 200;

    private Claim[] claims = new Claim[MAX_CLAIMS];
    private int claimCount = 0;
    private int claimSeq = 0;

    /**
     * Generates the next unique sequential claim ID ({@code "C1"}, {@code "C2"}, ...).
     *
     * @return newly generated claim ID
     */
    public String generateNextId() {
        String candidate;
        do {
            claimSeq++;
            candidate = "C" + claimSeq;
        } while (indexOfId(candidate) != -1);
        return candidate;
    }

    /**
     * Adds a claim directly to storage (used for seeding or Phase 3 file loading).
     *
     * @param claim the claim to store
     * @throws StorageFullException  if claim storage has reached {@link #MAX_CLAIMS}
     * @throws InvalidInputException if {@code claim} is null or has a duplicate ID
     */
    public void addClaim(Claim claim) throws StorageFullException, InvalidInputException {
        if (claim == null) {
            throw new InvalidInputException("Claim must not be null.");
        }
        if (indexOfId(claim.getId()) != -1) {
            throw new InvalidInputException("Duplicate claim ID: '" + claim.getId() + "' already exists.");
        }
        if (claimCount >= claims.length) {
            throw new StorageFullException("Claim storage is full (maximum capacity " + claims.length + " reached).");
        }
        claims[claimCount++] = claim;
        syncSequenceCounter(claim.getId());
    }

    /**
     * Finds a claim by its unique ID.
     *
     * @param claimId claim ID (e.g., {@code "C1"})
     * @return matching {@link Claim}
     * @throws ItemNotFoundException if no claim matches {@code claimId}
     */
    public Claim findById(String claimId) throws ItemNotFoundException {
        int index = indexOfId(claimId);
        if (index == -1) {
            throw new ItemNotFoundException("Claim not found with ID '" + claimId + "'.");
        }
        return claims[index];
    }

    /**
     * Returns a tightly sized plain array copy of all stored claims.
     *
     * @return plain {@code Claim[]} of length {@code claimCount}
     */
    public Claim[] getAllClaims() {
        Claim[] result = new Claim[claimCount];
        for (int i = 0; i < claimCount; i++) {
            result[i] = claims[i];
        }
        return result;
    }

    /**
     * Returns the current number of stored claims.
     *
     * @return claim count
     */
    public int getClaimCount() {
        return claimCount;
    }

    /**
     * Returns all claims matching the given status, manually sorted:
     * {@link Claim#STATUS_PENDING} ascending by {@code createdAt} (oldest queue item first);
     * all other statuses descending by {@code createdAt} (most recent first).
     *
     * @param status target claim status
     * @return tightly sized, manually sorted {@code Claim[]}
     */
    public Claim[] getClaimsByStatus(String status) {
        if (status == null || status.trim().isEmpty()) {
            return new Claim[0];
        }
        String target = status.trim().toUpperCase();
        Claim[] buffer = new Claim[claimCount];
        int matchCount = 0;

        for (int i = 0; i < claimCount; i++) {
            if (claims[i].getStatus().equalsIgnoreCase(target)) {
                buffer[matchCount++] = claims[i];
            }
        }

        boolean ascending = Claim.STATUS_PENDING.equals(target);
        for (int i = 0; i < matchCount - 1; i++) {
            int chosenIdx = i;
            for (int j = i + 1; j < matchCount; j++) {
                boolean better = ascending
                        ? (buffer[j].getCreatedAt() < buffer[chosenIdx].getCreatedAt())
                        : (buffer[j].getCreatedAt() > buffer[chosenIdx].getCreatedAt());
                if (better) {
                    chosenIdx = j;
                }
            }
            if (chosenIdx != i) {
                Claim temp = buffer[i];
                buffer[i] = buffer[chosenIdx];
                buffer[chosenIdx] = temp;
            }
        }

        Claim[] result = new Claim[matchCount];
        for (int i = 0; i < matchCount; i++) {
            result[i] = buffer[i];
        }
        return result;
    }

    /**
     * Checks whether a Lost item report currently has an active ({@code PENDING} or {@code APPROVED}) claim.
     *
     * @param lostId Lost item report ID
     * @return {@code true} if an active claim references {@code lostId}, {@code false} otherwise
     */
    public boolean hasActiveClaimForLost(String lostId) {
        if (lostId == null || lostId.trim().isEmpty()) {
            return false;
        }
        String target = lostId.trim();
        for (int i = 0; i < claimCount; i++) {
            Claim c = claims[i];
            if (c.getLostId().equals(target)
                    && (Claim.STATUS_PENDING.equals(c.getStatus()) || Claim.STATUS_APPROVED.equals(c.getStatus()))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Checks whether a Lost item report currently has an {@code APPROVED} claim handover in progress.
     *
     * @param lostId Lost item report ID
     * @return {@code true} if an APPROVED claim references {@code lostId}, {@code false} otherwise
     */
    public boolean hasApprovedClaimForLost(String lostId) {
        if (lostId == null || lostId.trim().isEmpty()) {
            return false;
        }
        String target = lostId.trim();
        for (int i = 0; i < claimCount; i++) {
            Claim c = claims[i];
            if (c.getLostId().equals(target) && Claim.STATUS_APPROVED.equals(c.getStatus())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Checks whether a Found item report currently has an {@code APPROVED} claim.
     *
     * @param foundId Found item report ID
     * @return {@code true} if an APPROVED claim references {@code foundId}, {@code false} otherwise
     */
    public boolean hasApprovedClaimForFound(String foundId) {
        if (foundId == null || foundId.trim().isEmpty()) {
            return false;
        }
        String target = foundId.trim();
        for (int i = 0; i < claimCount; i++) {
            Claim c = claims[i];
            if (c.getFoundId().equals(target) && Claim.STATUS_APPROVED.equals(c.getStatus())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Submits a new ownership claim after enforcing all UM FindBack claim eligibility rules.
     *
     * @param newClaim    the claim to submit
     * @param itemService item service used to validate referenced Found and optional Lost reports
     * @throws ItemNotFoundException if the referenced Found item (or linked Lost item) does not exist
     * @throws InvalidInputException if arguments are null or duplicate claim ID occurs
     * @throws InvalidClaimException if self-claiming, claiming an inactive/already-approved item,
     *                               submitting a duplicate claim, or linking a Lost report that already has an active claim
     * @throws StorageFullException  if claim storage has reached capacity
     */
    public void submitClaim(Claim newClaim, ItemService itemService)
            throws ItemNotFoundException, InvalidInputException, InvalidClaimException, StorageFullException {
        if (newClaim == null || itemService == null) {
            throw new InvalidInputException("Claim and ItemService must not be null.");
        }

        Item foundItem = itemService.findById(newClaim.getFoundId());
        if (!Item.TYPE_FOUND.equals(foundItem.getReportType())) {
            throw new InvalidClaimException("Report '" + foundItem.getId() + "' is not a FOUND item.");
        }
        if (!Item.STATUS_ACTIVE.equals(foundItem.getStatus())) {
            throw new InvalidClaimException("Cannot claim FOUND item '" + foundItem.getId() + "' with status " + foundItem.getStatus() + ".");
        }
        if (newClaim.getClaimantId().equals(foundItem.getOwnerId())) {
            throw new InvalidClaimException("Students cannot claim their own found item report ('" + foundItem.getId() + "').");
        }
        if (hasApprovedClaimForFound(foundItem.getId())) {
            throw new InvalidClaimException("FOUND item '" + foundItem.getId() + "' already has an APPROVED claim.");
        }

        for (int i = 0; i < claimCount; i++) {
            Claim existing = claims[i];
            if (existing.getFoundId().equals(foundItem.getId())
                    && existing.getClaimantId().equals(newClaim.getClaimantId())
                    && (Claim.STATUS_PENDING.equals(existing.getStatus()) || Claim.STATUS_APPROVED.equals(existing.getStatus()))) {
                throw new InvalidClaimException("User '" + newClaim.getClaimantId()
                        + "' already has an active claim on FOUND item '" + foundItem.getId() + "'.");
            }
        }

        if (!newClaim.getLostId().isEmpty()) {
            Item lostItem = itemService.findById(newClaim.getLostId());
            if (!Item.TYPE_LOST.equals(lostItem.getReportType())) {
                throw new InvalidClaimException("Linked report '" + lostItem.getId() + "' is not a LOST item.");
            }
            if (!Item.STATUS_ACTIVE.equals(lostItem.getStatus())) {
                throw new InvalidClaimException("Linked LOST report '" + lostItem.getId() + "' is not ACTIVE.");
            }
            if (!lostItem.getOwnerId().equals(newClaim.getClaimantId())) {
                throw new InvalidClaimException("Claimant '" + newClaim.getClaimantId()
                        + "' does not own linked LOST report '" + lostItem.getId() + "'.");
            }
            if (hasActiveClaimForLost(newClaim.getLostId())) {
                throw new InvalidClaimException("Linked LOST report '" + newClaim.getLostId()
                        + "' already has an active claim.");
            }
        }

        addClaim(newClaim);
    }

    /**
     * Approves a PENDING claim on behalf of an authorized campus moderator, generates a
     * 6-digit numeric handover code, and automatically rejects all competing PENDING claims
     * for the same Found item.
     *
     * @param claimId   ID of the claim to approve
     * @param moderator user performing moderation (must satisfy {@link User#canModerateClaims()})
     * @return the approved {@link Claim}
     * @throws ItemNotFoundException if the claim does not exist
     * @throws InvalidInputException if moderator lacks permission or internal approval validation fails
     * @throws InvalidClaimException if the claim is not currently PENDING
     */
    public Claim approveClaim(String claimId, User moderator)
            throws ItemNotFoundException, InvalidInputException, InvalidClaimException {
        if (moderator == null || !moderator.canModerateClaims()) {
            throw new InvalidInputException("Moderator privileges are required to approve claims.");
        }
        Claim claim = findById(claimId);
        if (!Claim.STATUS_PENDING.equals(claim.getStatus())) {
            throw new InvalidClaimException("Only PENDING claims can be approved (claim '" + claimId + "' is " + claim.getStatus() + ").");
        }

        String handoverCode = String.valueOf(100000 + (int) (Math.random() * 900000));
        claim.approve(handoverCode);

        // Auto-reject all competing PENDING claims on the same FOUND item
        for (int i = 0; i < claimCount; i++) {
            Claim other = claims[i];
            if (!other.getId().equals(claim.getId())
                    && other.getFoundId().equals(claim.getFoundId())
                    && Claim.STATUS_PENDING.equals(other.getStatus())) {
                other.reject("Item claimed by owner", "Another claim for this item was verified and approved.");
            }
        }
        return claim;
    }

    /**
     * Rejects a PENDING claim on behalf of an authorized campus moderator.
     *
     * @param claimId   ID of the claim to reject
     * @param moderator user performing moderation (must satisfy {@link User#canModerateClaims()})
     * @param reason    mandatory rejection reason
     * @param note      optional moderator explanation note
     * @throws ItemNotFoundException if the claim does not exist
     * @throws InvalidInputException if moderator lacks permission or {@code reason} is blank
     * @throws InvalidClaimException if the claim is not currently PENDING
     */
    public void rejectClaim(String claimId, User moderator, String reason, String note)
            throws ItemNotFoundException, InvalidInputException, InvalidClaimException {
        if (moderator == null || !moderator.canModerateClaims()) {
            throw new InvalidInputException("Moderator privileges are required to reject claims.");
        }
        Claim claim = findById(claimId);
        if (!Claim.STATUS_PENDING.equals(claim.getStatus())) {
            throw new InvalidClaimException("Only PENDING claims can be rejected (claim '" + claimId + "' is " + claim.getStatus() + ").");
        }
        claim.reject(reason, note);
    }

    /**
     * Proposes or reschedules a campus handover meeting for an APPROVED claim.
     *
     * @param claimId     ID of the approved claim
     * @param userId      user ID of the claimant or finder proposing the meeting
     * @param itemService item service used to verify the finder's identity
     * @param locationId  campus handover location ID or alias
     * @param dateIso     meeting date in ISO {@code YYYY-MM-DD} format (must not be in the past)
     * @param timeHHmm    meeting time in 24-hour {@code HH:mm} format
     * @throws ItemNotFoundException if the claim or its Found item does not exist
     * @throws InvalidInputException if date/time/location is invalid or date is in the past
     * @throws InvalidClaimException if user is not a participant or claim is not APPROVED
     */
    public void proposeMeeting(
            String claimId,
            String userId,
            ItemService itemService,
            String locationId,
            String dateIso,
            String timeHHmm
    ) throws ItemNotFoundException, InvalidInputException, InvalidClaimException {
        if (itemService == null) {
            throw new InvalidInputException("ItemService must not be null.");
        }
        String validUser = User.requireNonBlank(userId, "User ID");
        Claim claim = findById(claimId);
        Item foundItem = itemService.findById(claim.getFoundId());

        boolean isParticipant = validUser.equals(claim.getClaimantId()) || validUser.equals(foundItem.getOwnerId());
        if (!isParticipant) {
            throw new InvalidClaimException("User '" + validUser + "' is neither the claimant nor the finder for claim '" + claimId + "'.");
        }
        if (!Claim.STATUS_APPROVED.equals(claim.getStatus())) {
            throw new InvalidClaimException("Meeting can only be proposed for APPROVED claims (status is " + claim.getStatus() + ").");
        }

        String trimmedDate = User.requireNonBlank(dateIso, "Meeting date");
        LocalDate parsedDate;
        try {
            parsedDate = LocalDate.parse(trimmedDate);
        } catch (DateTimeParseException e) {
            throw new InvalidInputException("Meeting date must be ISO YYYY-MM-DD: '" + trimmedDate + "'.", e);
        }
        if (parsedDate.isBefore(LocalDate.now())) {
            throw new InvalidInputException("Meeting date (" + parsedDate + ") cannot be in the past.");
        }

        String trimmedLocation = User.requireNonBlank(locationId, "Meeting location");
        String resolvedLocation = CampusCatalog.resolveLocationId(trimmedLocation);
        String finalLocation = (resolvedLocation != null) ? resolvedLocation : trimmedLocation;

        claim.proposeMeeting(finalLocation, trimmedDate, timeHHmm, validUser);
    }

    /**
     * Accepts the active meeting proposal on an APPROVED claim by the counterparty.
     *
     * @param claimId     ID of the approved claim
     * @param userId      user ID of the counterparty accepting the proposal
     * @param itemService item service used to verify participant membership
     * @throws ItemNotFoundException if the claim or its Found item does not exist
     * @throws InvalidInputException if arguments are null/blank
     * @throws InvalidClaimException if user is not a participant, tries to self-confirm, or no proposal exists
     */
    public void acceptProposal(String claimId, String userId, ItemService itemService)
            throws ItemNotFoundException, InvalidInputException, InvalidClaimException {
        if (itemService == null) {
            throw new InvalidInputException("ItemService must not be null.");
        }
        String validUser = User.requireNonBlank(userId, "User ID");
        Claim claim = findById(claimId);
        Item foundItem = itemService.findById(claim.getFoundId());

        boolean isParticipant = validUser.equals(claim.getClaimantId()) || validUser.equals(foundItem.getOwnerId());
        if (!isParticipant) {
            throw new InvalidClaimException("User '" + validUser + "' is not authorized to accept the proposal for claim '" + claimId + "'.");
        }
        claim.confirmMeeting(validUser);
    }

    /**
     * Verifies and completes physical item handover using the 6-digit handover code.
     * Marks the claim {@link Claim#STATUS_COMPLETED} and transitions both the Found item
     * and any linked Lost item to {@link Item#STATUS_RECOVERED}.
     *
     * @param claimId     ID of the approved claim
     * @param finderId    user ID of the finder confirming handover
     * @param enteredCode 6-digit numeric handover code provided by the claimant at meetup
     * @param itemService item service used to verify and mark items recovered
     * @throws ItemNotFoundException if the claim or referenced item does not exist
     * @throws InvalidInputException if required parameters are null/blank
     * @throws InvalidClaimException if finder mismatch, non-APPROVED claim, non-ACTIVE item,
     *                               unconfirmed meeting, or incorrect handover code
     */
    public void confirmHandover(String claimId, String finderId, String enteredCode, ItemService itemService)
            throws ItemNotFoundException, InvalidInputException, InvalidClaimException {
        if (itemService == null) {
            throw new InvalidInputException("ItemService must not be null.");
        }
        String validFinder = User.requireNonBlank(finderId, "Finder ID");
        Claim claim = findById(claimId);
        Item foundItem = itemService.findById(claim.getFoundId());

        if (!foundItem.getOwnerId().equals(validFinder)) {
            throw new InvalidClaimException("Only the finder ('" + foundItem.getOwnerId() + "') can confirm handover for claim '" + claimId + "'.");
        }
        if (!Claim.STATUS_APPROVED.equals(claim.getStatus())) {
            throw new InvalidClaimException("Claim '" + claimId + "' must be APPROVED before handover (status is " + claim.getStatus() + ").");
        }
        if (!Item.STATUS_ACTIVE.equals(foundItem.getStatus())) {
            throw new InvalidClaimException("FOUND item '" + foundItem.getId() + "' is not ACTIVE (status is " + foundItem.getStatus() + ").");
        }

        String collectedLocation = !claim.getProposalLocation().isEmpty()
                ? claim.getProposalLocation()
                : (foundItem.getLocationCount() > 0 ? foundItem.getLocations()[0] : "campus");
        claim.completeHandover(enteredCode, collectedLocation);

        foundItem.markRecovered();
        if (!claim.getLostId().isEmpty()) {
            Item lostItem = itemService.findById(claim.getLostId());
            if (Item.STATUS_ACTIVE.equals(lostItem.getStatus())) {
                lostItem.markRecovered();
            }
        }
    }

    /**
     * Submits a thank-you message from the item owner (claimant) to the finder after handover completion.
     *
     * @param claimId ID of the completed claim
     * @param ownerId user ID of the claimant
     * @param message non-blank thank-you message
     * @throws ItemNotFoundException if the claim does not exist
     * @throws InvalidInputException if {@code ownerId} or {@code message} is null/blank
     * @throws InvalidClaimException if {@code ownerId} is not the claimant or claim is not COMPLETED
     */
    public void submitThanks(String claimId, String ownerId, String message)
            throws ItemNotFoundException, InvalidInputException, InvalidClaimException {
        String validOwner = User.requireNonBlank(ownerId, "Owner ID");
        String validMessage = User.requireNonBlank(message, "Thank-you message");
        Claim claim = findById(claimId);

        if (!claim.getClaimantId().equals(validOwner)) {
            throw new InvalidClaimException("Only the claimant ('" + claim.getClaimantId() + "') can submit a thank-you message for claim '" + claimId + "'.");
        }
        if (!Claim.STATUS_COMPLETED.equals(claim.getStatus())) {
            throw new InvalidClaimException("Thank-you message can only be submitted for COMPLETED claims (status is " + claim.getStatus() + ").");
        }
        claim.setThanksMessage(validMessage);
    }

    /**
     * Auto-rejects all open ({@code PENDING} or {@code APPROVED}) claims referencing the given item ID
     * (as either {@code foundId} or {@code lostId}). Called by {@link ItemService} on report deletion or takedown.
     *
     * @param itemId ID of the deleted or taken-down item report
     * @param reason non-blank system/moderation closure reason
     * @throws InvalidInputException if {@code reason} is null or blank
     */
    public void autoRejectOpenClaimsForItem(String itemId, String reason) throws InvalidInputException {
        if (itemId == null || itemId.trim().isEmpty()) {
            return;
        }
        String validReason = User.requireNonBlank(reason, "Auto-reject reason");
        String target = itemId.trim();
        for (int i = 0; i < claimCount; i++) {
            Claim c = claims[i];
            boolean matchesItem = c.getFoundId().equals(target) || c.getLostId().equals(target);
            boolean isOpen = Claim.STATUS_PENDING.equals(c.getStatus()) || Claim.STATUS_APPROVED.equals(c.getStatus());
            if (matchesItem && isOpen) {
                c.forceReject(validReason, "Automatically closed due to item report status change.");
            }
        }
    }

    private int indexOfId(String claimId) {
        if (claimId == null || claimId.trim().isEmpty()) {
            return -1;
        }
        String target = claimId.trim();
        for (int i = 0; i < claimCount; i++) {
            if (claims[i].getId().equals(target)) {
                return i;
            }
        }
        return -1;
    }

    private void syncSequenceCounter(String id) {
        if (id == null || id.length() < 2 || id.charAt(0) != 'C') {
            return;
        }
        String suffix = id.substring(1);
        for (int i = 0; i < suffix.length(); i++) {
            char ch = suffix.charAt(i);
            if (ch < '0' || ch > '9') {
                return;
            }
        }
        int num = Integer.parseInt(suffix);
        if (num > claimSeq) {
            claimSeq = num;
        }
    }
}
