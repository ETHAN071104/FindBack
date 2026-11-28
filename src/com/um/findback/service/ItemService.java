package com.um.findback.service;

import com.um.findback.exception.InvalidClaimException;
import com.um.findback.exception.InvalidInputException;
import com.um.findback.exception.ItemNotFoundException;
import com.um.findback.exception.StorageFullException;
import com.um.findback.model.Item;
import com.um.findback.model.User;
import com.um.findback.util.CampusCatalog;

import java.time.LocalDate;

/**
 * Plain-array storage and business-rule service managing Lost and Found {@link Item} reports.
 * All searching, filtering, sorting, and deletion are implemented manually with plain arrays.
 */
public class ItemService {

    /** Maximum number of item reports stored in memory. */
    public static final int MAX_ITEMS = 200;

    private Item[] items = new Item[MAX_ITEMS];
    private int itemCount = 0;
    private int lostSeq = 0;
    private int foundSeq = 0;

    /**
     * Generates the next unique sequential ID for a Lost ({@code "L1"}, {@code "L2"}, ...)
     * or Found ({@code "F1"}, {@code "F2"}, ...) item report.
     *
     * @param reportType {@link Item#TYPE_LOST} or {@link Item#TYPE_FOUND}
     * @return newly generated report ID
     * @throws InvalidInputException if {@code reportType} is neither LOST nor FOUND
     */
    public String generateNextId(String reportType) throws InvalidInputException {
        String normalized = User.requireNonBlank(reportType, "Report type").toUpperCase();
        if (Item.TYPE_LOST.equals(normalized)) {
            String candidate;
            do {
                lostSeq++;
                candidate = "L" + lostSeq;
            } while (indexOfId(candidate) != -1);
            return candidate;
        }
        if (Item.TYPE_FOUND.equals(normalized)) {
            String candidate;
            do {
                foundSeq++;
                candidate = "F" + foundSeq;
            } while (indexOfId(candidate) != -1);
            return candidate;
        }
        throw new InvalidInputException("Invalid report type for ID generation: '" + reportType + "'.");
    }

    /**
     * Adds an item report to storage after validating non-null input, duplicate IDs, and capacity.
     * Also synchronizes internal ID sequence counters when loading or seeding pre-numbered reports.
     *
     * @param item the item report to add
     * @throws StorageFullException  if storage has reached {@link #MAX_ITEMS}
     * @throws InvalidInputException if {@code item} is null or an item with the same ID already exists
     */
    public void addItem(Item item) throws StorageFullException, InvalidInputException {
        if (item == null) {
            throw new InvalidInputException("Item must not be null.");
        }
        if (indexOfId(item.getId()) != -1) {
            throw new InvalidInputException("Duplicate item ID: '" + item.getId() + "' already exists.");
        }
        if (itemCount >= items.length) {
            throw new StorageFullException("Item storage is full (maximum capacity " + items.length + " reached).");
        }
        items[itemCount++] = item;
        syncSequenceCounter(item.getId());
    }

    /**
     * Finds an item report by its unique ID.
     *
     * @param id report ID (e.g., {@code "L1"}, {@code "F1"})
     * @return matching {@link Item}
     * @throws ItemNotFoundException if no report exists with the given ID
     */
    public Item findById(String id) throws ItemNotFoundException {
        int index = indexOfId(id);
        if (index == -1) {
            throw new ItemNotFoundException("Item report not found with ID '" + id + "'.");
        }
        return items[index];
    }

    /**
     * Returns a tightly sized plain array copy of all stored item reports.
     *
     * @return plain {@code Item[]} of length {@code itemCount}
     */
    public Item[] getAllItems() {
        Item[] result = new Item[itemCount];
        for (int i = 0; i < itemCount; i++) {
            result[i] = items[i];
        }
        return result;
    }

    /**
     * Returns the current number of stored item reports.
     *
     * @return item count
     */
    public int getItemCount() {
        return itemCount;
    }

    /**
     * Returns all item reports submitted by a specific user ID.
     *
     * @param ownerId reporter user ID
     * @return tightly sized plain {@code Item[]} owned by {@code ownerId}
     */
    public Item[] getItemsByOwner(String ownerId) {
        if (ownerId == null || ownerId.trim().isEmpty()) {
            return new Item[0];
        }
        String target = ownerId.trim();
        int matchCount = 0;
        for (int i = 0; i < itemCount; i++) {
            if (items[i].getOwnerId().equals(target)) {
                matchCount++;
            }
        }
        Item[] result = new Item[matchCount];
        int out = 0;
        for (int i = 0; i < itemCount; i++) {
            if (items[i].getOwnerId().equals(target)) {
                result[out++] = items[i];
            }
        }
        return result;
    }

    /**
     * Updates an existing ACTIVE item report after verifying ownership and claim lock rules.
     * Editing a FOUND item that already has an APPROVED claim is blocked with {@link InvalidClaimException}.
     *
     * @param id              report ID to update
     * @param requesterId     user ID requesting the update (must match item owner)
     * @param subCategory     updated sub-category (if null/blank, keeps existing)
     * @param name            updated optional title (if null, keeps existing)
     * @param brand           updated optional brand (if null, keeps existing)
     * @param description     updated description (if null, keeps existing)
     * @param colors          optional replacement colors array (pass null to keep existing)
     * @param colorCount      active length of {@code colors}
     * @param colorNotSure    updated colorNotSure flag (LOST reports only)
     * @param locations       optional replacement locations array (pass null to keep existing)
     * @param locationCount   active length of {@code locations}
     * @param locationNotSure updated locationNotSure flag (LOST reports only)
     * @param dateFrom        updated start date in ISO {@code YYYY-MM-DD} (if null/blank, keeps existing)
     * @param dateTo          updated end date in ISO {@code YYYY-MM-DD} (if null/blank, keeps existing)
     * @param times           optional replacement time-window array (pass null to keep existing)
     * @param timeCount       active length of {@code times}
     * @param claimService    claim service used to verify whether an APPROVED claim locks editing
     * @return the updated {@link Item}
     * @throws ItemNotFoundException if the item does not exist
     * @throws InvalidInputException if ownership fails, status is not ACTIVE, or any field is invalid
     * @throws InvalidClaimException if a FOUND item already has an APPROVED claim
     * @throws StorageFullException  if any replacement array exceeds item field capacities
     */
    public Item updateItem(
            String id,
            String requesterId,
            String subCategory,
            String name,
            String brand,
            String description,
            String[] colors,
            int colorCount,
            boolean colorNotSure,
            String[] locations,
            int locationCount,
            boolean locationNotSure,
            String dateFrom,
            String dateTo,
            String[] times,
            int timeCount,
            ClaimService claimService
    ) throws ItemNotFoundException, InvalidInputException, InvalidClaimException, StorageFullException {
        Item item = findById(id);
        String validRequester = User.requireNonBlank(requesterId, "Requester ID");

        if (!item.getOwnerId().equals(validRequester)) {
            throw new InvalidInputException("User '" + validRequester + "' does not own report '" + id + "'.");
        }
        if (!Item.STATUS_ACTIVE.equals(item.getStatus())) {
            throw new InvalidInputException("Cannot edit report '" + id + "' with status " + item.getStatus() + ".");
        }
        if (Item.TYPE_FOUND.equals(item.getReportType())
                && claimService != null
                && claimService.hasApprovedClaimForFound(id)) {
            throw new InvalidClaimException("Cannot edit FOUND report '" + id + "' because an APPROVED claim is already in progress.");
        }

        if (subCategory != null && !subCategory.trim().isEmpty()) {
            item.setSubCategory(subCategory);
        }
        if (name != null) {
            item.setName(name);
        }
        if (brand != null) {
            item.setBrand(brand);
        }
        if (description != null) {
            item.setDescription(description);
        }

        item.setColorNotSure(colorNotSure);
        if (colors != null) {
            if (colorCount < 0 || colorCount > colors.length) {
                throw new InvalidInputException("Invalid colorCount: " + colorCount + ".");
            }
            item.clearColors();
            for (int i = 0; i < colorCount; i++) {
                item.addColor(colors[i]);
            }
        }

        item.setLocationNotSure(locationNotSure);
        if (locations != null) {
            if (locationCount < 0 || locationCount > locations.length) {
                throw new InvalidInputException("Invalid locationCount: " + locationCount + ".");
            }
            item.clearLocations();
            for (int i = 0; i < locationCount; i++) {
                item.addLocation(locations[i]);
            }
        }

        String nextFrom = (dateFrom != null && !dateFrom.trim().isEmpty()) ? dateFrom : item.getDateFrom();
        String nextTo = (dateTo != null && !dateTo.trim().isEmpty()) ? dateTo : item.getDateTo();
        item.setDateRange(nextFrom, nextTo);

        if (times != null) {
            if (timeCount < 0 || timeCount > times.length) {
                throw new InvalidInputException("Invalid timeCount: " + timeCount + ".");
            }
            item.clearTimes();
            for (int i = 0; i < timeCount; i++) {
                item.addTime(times[i]);
            }
        }

        return item;
    }

    /**
     * Marks a student's own LOST report as {@link Item#STATUS_RECOVERED} when they
     * found the item themselves outside the claim handover flow.
     *
     * @param lostItemId   ID of the LOST item report
     * @param requesterId  user ID of the report owner
     * @param claimService claim service used to ensure no active claim exists on this report
     * @throws ItemNotFoundException if the report does not exist
     * @throws InvalidInputException if not owned by requester, not a LOST item, or not ACTIVE
     * @throws InvalidClaimException if a PENDING or APPROVED claim exists for this LOST report
     */
    public void markRecoveredBySelf(String lostItemId, String requesterId, ClaimService claimService)
            throws ItemNotFoundException, InvalidInputException, InvalidClaimException {
        Item item = findById(lostItemId);
        String validRequester = User.requireNonBlank(requesterId, "Requester ID");

        if (!item.getOwnerId().equals(validRequester)) {
            throw new InvalidInputException("User '" + validRequester + "' does not own report '" + lostItemId + "'.");
        }
        if (!Item.TYPE_LOST.equals(item.getReportType())) {
            throw new InvalidInputException("Only LOST reports can be marked as self-recovered.");
        }
        if (!Item.STATUS_ACTIVE.equals(item.getStatus())) {
            throw new InvalidInputException("Report '" + lostItemId + "' is already " + item.getStatus() + ".");
        }
        if (claimService != null && claimService.hasActiveClaimForLost(lostItemId)) {
            throw new InvalidClaimException("Cannot self-recover LOST report '" + lostItemId + "' while a PENDING or APPROVED claim is active.");
        }
        item.markRecovered();
    }

    /**
     * Deletes an item report owned by the requester.
     * Blocks deletion if an APPROVED claim handover is in progress, auto-rejects any
     * remaining PENDING claims referencing the report, and removes the item via left-shift array deletion.
     *
     * @param id           report ID to delete
     * @param requesterId  user ID of the report owner
     * @param claimService claim service used to check active claims and auto-reject pending ones
     * @throws ItemNotFoundException if the report does not exist
     * @throws InvalidInputException if the requester does not own the report
     * @throws InvalidClaimException if an APPROVED claim is currently in progress on this report
     */
    public void deleteItem(String id, String requesterId, ClaimService claimService)
            throws ItemNotFoundException, InvalidInputException, InvalidClaimException {
        int index = indexOfId(id);
        if (index == -1) {
            throw new ItemNotFoundException("Item report not found with ID '" + id + "'.");
        }
        Item item = items[index];
        String validRequester = User.requireNonBlank(requesterId, "Requester ID");

        if (!item.getOwnerId().equals(validRequester)) {
            throw new InvalidInputException("User '" + validRequester + "' is not authorized to delete report '" + id + "'.");
        }
        if (claimService != null) {
            boolean approvedInProgress = Item.TYPE_FOUND.equals(item.getReportType())
                    ? claimService.hasApprovedClaimForFound(id)
                    : claimService.hasApprovedClaimForLost(id);
            if (approvedInProgress) {
                throw new InvalidClaimException("Cannot delete report '" + id + "' while an APPROVED claim handover is in progress.");
            }
            claimService.autoRejectOpenClaimsForItem(id, "Item report deleted by owner");
        }

        for (int j = index; j < itemCount - 1; j++) {
            items[j] = items[j + 1];
        }
        items[--itemCount] = null;
    }

    /**
     * Allows an authorized campus administrator to take down a report, marking it
     * {@link Item#STATUS_REMOVED} and auto-rejecting all PENDING or APPROVED claims referencing it.
     *
     * @param id           report ID to take down
     * @param moderator    user executing the takedown (must satisfy {@link User#canTakeDownReports()})
     * @param reason       mandatory moderation reason
     * @param claimService claim service used to auto-reject open claims
     * @throws ItemNotFoundException if the report does not exist
     * @throws InvalidInputException if moderator lacks permission, reason is blank, or status transition is illegal
     */
    public void takeDownItem(String id, User moderator, String reason, ClaimService claimService)
            throws ItemNotFoundException, InvalidInputException {
        if (moderator == null || !moderator.canTakeDownReports()) {
            throw new InvalidInputException("Moderator privileges are required to take down reports.");
        }
        String validReason = User.requireNonBlank(reason, "Take-down reason");
        Item item = findById(id);
        item.markRemoved(validReason);

        if (claimService != null) {
            claimService.autoRejectOpenClaimsForItem(id, "Report removed by moderator: " + validReason);
        }
    }

    /**
     * Searches public FOUND items for the Browse view.
     * Strictly includes ONLY {@code FOUND} items with status {@code ACTIVE} that do NOT have an
     * {@code APPROVED} claim. Applies optional keyword, category/group, color, location, and
     * recency filters, then sorts manually by {@code dateFrom} descending and {@code createdAt} descending.
     *
     * @param keyword         optional search text (matches display title, name, brand, subCategory, group, or location name)
     * @param categoryOrGroup optional sub-category or category group filter
     * @param colors          optional plain array of color filters (item matches if it has ANY listed color)
     * @param colorCount      active count of {@code colors}
     * @param locations       optional plain array of location IDs/aliases (item matches if it has ANY listed location)
     * @param locCount        active count of {@code locations}
     * @param maxDaysAgo      recency filter ({@code 0} = today, {@code 3} = last 3 days, {@code 7} = last 7 days, {@code -1} = any time)
     * @param claimService    claim service used to exclude items with an APPROVED claim
     * @return tightly sized, manually sorted {@code Item[]} matching all filters
     */
    public Item[] searchPublicFoundItems(
            String keyword,
            String categoryOrGroup,
            String[] colors,
            int colorCount,
            String[] locations,
            int locCount,
            int maxDaysAgo,
            ClaimService claimService
    ) {
        Item[] buffer = new Item[itemCount];
        int matchCount = 0;

        String kw = (keyword == null) ? "" : keyword.trim().toLowerCase();
        String catFilter = (categoryOrGroup == null) ? "" : categoryOrGroup.trim();
        LocalDate cutoffDate = (maxDaysAgo >= 0) ? LocalDate.now().minusDays(maxDaysAgo) : null;

        for (int i = 0; i < itemCount; i++) {
            Item candidate = items[i];
            if (!Item.TYPE_FOUND.equals(candidate.getReportType())) {
                continue;
            }
            if (!Item.STATUS_ACTIVE.equals(candidate.getStatus())) {
                continue;
            }
            if (claimService != null && claimService.hasApprovedClaimForFound(candidate.getId())) {
                continue;
            }
            if (!kw.isEmpty() && !matchesKeyword(candidate, kw)) {
                continue;
            }
            if (!catFilter.isEmpty() && !matchesCategoryOrGroup(candidate, catFilter)) {
                continue;
            }
            if (colors != null && colorCount > 0 && !matchesAnyColor(candidate, colors, colorCount)) {
                continue;
            }
            if (locations != null && locCount > 0 && !matchesAnyLocation(candidate, locations, locCount)) {
                continue;
            }
            if (cutoffDate != null) {
                LocalDate itemDate = LocalDate.parse(candidate.getDateFrom());
                if (itemDate.isBefore(cutoffDate)) {
                    continue;
                }
            }
            buffer[matchCount++] = candidate;
        }

        // Manual Selection Sort: dateFrom descending, then createdAt descending
        for (int i = 0; i < matchCount - 1; i++) {
            int bestIdx = i;
            for (int j = i + 1; j < matchCount; j++) {
                if (isNewerItem(buffer[j], buffer[bestIdx])) {
                    bestIdx = j;
                }
            }
            if (bestIdx != i) {
                Item temp = buffer[i];
                buffer[i] = buffer[bestIdx];
                buffer[bestIdx] = temp;
            }
        }

        Item[] result = new Item[matchCount];
        for (int i = 0; i < matchCount; i++) {
            result[i] = buffer[i];
        }
        return result;
    }

    private static boolean isNewerItem(Item a, Item b) {
        int dateCmp = a.getDateFrom().compareTo(b.getDateFrom());
        if (dateCmp != 0) {
            return dateCmp > 0;
        }
        return a.getCreatedAt() > b.getCreatedAt();
    }

    private static boolean matchesKeyword(Item item, String lowerKeyword) {
        if (item.getDisplayTitle().toLowerCase().contains(lowerKeyword)) {
            return true;
        }
        if (item.getName().toLowerCase().contains(lowerKeyword)) {
            return true;
        }
        if (item.getBrand().toLowerCase().contains(lowerKeyword)) {
            return true;
        }
        if (item.getSubCategory().toLowerCase().contains(lowerKeyword)) {
            return true;
        }
        String group = CampusCatalog.getGroupForSubCategory(item.getSubCategory());
        if (group != null && group.toLowerCase().contains(lowerKeyword)) {
            return true;
        }
        String[] locs = item.getLocations();
        for (int i = 0; i < locs.length; i++) {
            if (locs[i].toLowerCase().contains(lowerKeyword)) {
                return true;
            }
            String locName = CampusCatalog.getLocationName(locs[i]);
            if (locName.toLowerCase().contains(lowerKeyword)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesCategoryOrGroup(Item item, String categoryOrGroup) {
        if (item.getSubCategory().equalsIgnoreCase(categoryOrGroup)) {
            return true;
        }
        String group = CampusCatalog.getGroupForSubCategory(item.getSubCategory());
        return group != null && group.equalsIgnoreCase(categoryOrGroup);
    }

    private static boolean matchesAnyColor(Item item, String[] filterColors, int filterCount) {
        String[] itemColors = item.getColors();
        int limit = filterCount < filterColors.length ? filterCount : filterColors.length;
        for (int i = 0; i < limit; i++) {
            String target = filterColors[i];
            if (target == null || target.trim().isEmpty()) {
                continue;
            }
            for (int j = 0; j < itemColors.length; j++) {
                if (itemColors[j].equalsIgnoreCase(target.trim())) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean matchesAnyLocation(Item item, String[] filterLocations, int filterCount) {
        String[] itemLocs = item.getLocations();
        int limit = filterCount < filterLocations.length ? filterCount : filterLocations.length;
        for (int i = 0; i < limit; i++) {
            String rawFilter = filterLocations[i];
            if (rawFilter == null || rawFilter.trim().isEmpty()) {
                continue;
            }
            String resolvedFilter = CampusCatalog.resolveLocationId(rawFilter);
            String filterKey = resolvedFilter != null ? resolvedFilter : rawFilter.trim();
            for (int j = 0; j < itemLocs.length; j++) {
                String resolvedItemLoc = CampusCatalog.resolveLocationId(itemLocs[j]);
                String itemKey = resolvedItemLoc != null ? resolvedItemLoc : itemLocs[j].trim();
                if (itemKey.equalsIgnoreCase(filterKey)) {
                    return true;
                }
            }
        }
        return false;
    }

    private int indexOfId(String id) {
        if (id == null || id.trim().isEmpty()) {
            return -1;
        }
        String target = id.trim();
        for (int i = 0; i < itemCount; i++) {
            if (items[i].getId().equals(target)) {
                return i;
            }
        }
        return -1;
    }

    private void syncSequenceCounter(String id) {
        if (id == null || id.length() < 2) {
            return;
        }
        char prefix = id.charAt(0);
        if (prefix != 'L' && prefix != 'F') {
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
        if (prefix == 'L' && num > lostSeq) {
            lostSeq = num;
        } else if (prefix == 'F' && num > foundSeq) {
            foundSeq = num;
        }
    }
}
