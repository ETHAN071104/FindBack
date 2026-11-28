package com.um.findback.model;

import com.um.findback.exception.InvalidInputException;
import com.um.findback.exception.StorageFullException;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/**
 * Concrete domain model representing both Lost and Found item reports in UM FindBack.
 * Uses fixed-size plain arrays paired with explicit integer counters for all
 * multi-valued attributes in strict compliance with the FOP hackathon constraints.
 */
public class Item {

    /** Report type constant for a lost item report. */
    public static final String TYPE_LOST = "LOST";
    /** Report type constant for a found item report. */
    public static final String TYPE_FOUND = "FOUND";

    /** Status constant for an active, searchable report. */
    public static final String STATUS_ACTIVE = "ACTIVE";
    /** Status constant for an item that has been recovered and handed over. */
    public static final String STATUS_RECOVERED = "RECOVERED";
    /** Status constant for a report taken down by an administrator or withdrawn. */
    public static final String STATUS_REMOVED = "REMOVED";

    /** Maximum number of colors stored on a single item report. */
    public static final int MAX_COLORS = 14;
    /** Maximum number of candidate locations stored on a single item report. */
    public static final int MAX_LOCATIONS = 12;
    /** Maximum number of time-of-day windows stored on a single item report. */
    public static final int MAX_TIMES = 4;
    /** Maximum number of photo paths attached to a found item report. */
    public static final int MAX_PHOTOS = 3;
    /** Maximum number of hidden candidate match IDs tracked on a lost item report. */
    public static final int MAX_HIDDEN_MATCHES = 50;
    /** Maximum number of AI-suggested field names tracked on an item report. */
    public static final int MAX_AI_FIELDS = 5;

    private String id;
    private String reportType;
    private String ownerId;
    private String subCategory;

    private String[] colors;
    private int colorCount;
    private boolean colorNotSure;

    private String name;
    private String brand;
    private String description;

    private String[] locations;
    private int locationCount;
    private boolean locationNotSure;

    private String dateFrom;
    private String dateTo;

    private String[] times;
    private int timeCount;

    private String[] photoPaths;
    private int photoCount;

    private String[] aiSuggestedFields;
    private int aiSuggestedFieldCount;

    private String[] hiddenMatchIds;
    private int hiddenMatchCount;

    private String status;
    private String removedReason;
    private long createdAt;

    /**
     * Constructs a new ACTIVE Item report with required core fields and current timestamp.
     *
     * @param id          unique report ID (e.g., {@code "L1"}, {@code "F1"})
     * @param reportType  report type ({@link #TYPE_LOST} or {@link #TYPE_FOUND})
     * @param ownerId     user ID of the reporter
     * @param subCategory item sub-category (e.g., {@code "Calculator"}, {@code "Water bottle"})
     * @param dateFrom    start date in ISO format {@code "YYYY-MM-DD"}
     * @param dateTo      end date in ISO format {@code "YYYY-MM-DD"} (defaults to {@code dateFrom} if null/blank; must equal {@code dateFrom} for FOUND items)
     * @throws InvalidInputException if any required field or date range is invalid
     */
    public Item(String id, String reportType, String ownerId, String subCategory,
                String dateFrom, String dateTo) throws InvalidInputException {
        this(id, reportType, ownerId, subCategory, "", "", "", dateFrom, dateTo,
                false, false, System.currentTimeMillis());
    }

    /**
     * Constructs a new ACTIVE Item report with full scalar metadata and an explicit creation timestamp.
     *
     * @param id              unique report ID
     * @param reportType      report type ({@link #TYPE_LOST} or {@link #TYPE_FOUND})
     * @param ownerId         user ID of the reporter
     * @param subCategory     item sub-category
     * @param name            optional item title
     * @param brand           optional brand name
     * @param description     private details (for FOUND) or optional details (for LOST)
     * @param dateFrom        start date in ISO format {@code "YYYY-MM-DD"}
     * @param dateTo          end date in ISO format {@code "YYYY-MM-DD"}
     * @param colorNotSure    whether reporter is unsure of color (applicable for LOST reports only)
     * @param locationNotSure whether reporter is unsure of location (applicable for LOST reports only)
     * @param createdAt       creation timestamp in epoch milliseconds
     * @throws InvalidInputException if any field, date format, or LOST/FOUND constraint is invalid
     */
    public Item(String id, String reportType, String ownerId, String subCategory,
                String name, String brand, String description,
                String dateFrom, String dateTo,
                boolean colorNotSure, boolean locationNotSure, long createdAt) throws InvalidInputException {
        this.id = User.requireNonBlank(id, "Item ID");
        this.reportType = validateReportType(reportType);
        this.ownerId = User.requireNonBlank(ownerId, "Owner ID");
        this.subCategory = User.requireNonBlank(subCategory, "Sub-category");

        this.colors = new String[MAX_COLORS];
        this.colorCount = 0;
        setColorNotSure(colorNotSure);

        this.name = normalizeOptional(name);
        this.brand = normalizeOptional(brand);
        this.description = normalizeOptional(description);

        this.locations = new String[MAX_LOCATIONS];
        this.locationCount = 0;
        setLocationNotSure(locationNotSure);

        setDateRange(dateFrom, dateTo);

        this.times = new String[MAX_TIMES];
        this.timeCount = 0;

        this.photoPaths = new String[MAX_PHOTOS];
        this.photoCount = 0;

        this.aiSuggestedFields = new String[MAX_AI_FIELDS];
        this.aiSuggestedFieldCount = 0;

        this.hiddenMatchIds = new String[MAX_HIDDEN_MATCHES];
        this.hiddenMatchCount = 0;

        this.status = STATUS_ACTIVE;
        this.removedReason = "";
        if (createdAt < 0) {
            throw new InvalidInputException("Created timestamp must not be negative.");
        }
        this.createdAt = createdAt;
    }

    private static String validateReportType(String type) throws InvalidInputException {
        String trimmed = User.requireNonBlank(type, "Report type").toUpperCase();
        if (!TYPE_LOST.equals(trimmed) && !TYPE_FOUND.equals(trimmed)) {
            throw new InvalidInputException("Report type must be '" + TYPE_LOST + "' or '" + TYPE_FOUND + "', got: '" + type + "'.");
        }
        return trimmed;
    }

    private static String normalizeOptional(String value) {
        return value == null ? "" : value.trim();
    }

    private static LocalDate parseIsoDate(String value, String fieldName) throws InvalidInputException {
        String trimmed = User.requireNonBlank(value, fieldName);
        try {
            return LocalDate.parse(trimmed);
        } catch (DateTimeParseException e) {
            throw new InvalidInputException(fieldName + " must be a valid ISO date (YYYY-MM-DD): '" + trimmed + "'.", e);
        }
    }

    /**
     * Validates and sets the report date range.
     * For FOUND items, {@code dateTo} defaults to {@code dateFrom} if blank and must equal {@code dateFrom}.
     * For LOST items, {@code dateTo} defaults to {@code dateFrom} if blank and must not precede {@code dateFrom}.
     *
     * @param dateFrom start date in ISO {@code YYYY-MM-DD} format
     * @param dateTo   end date in ISO {@code YYYY-MM-DD} format (optional)
     * @throws InvalidInputException if dates are malformed or inconsistent with the report type
     */
    public void setDateRange(String dateFrom, String dateTo) throws InvalidInputException {
        LocalDate fromDate = parseIsoDate(dateFrom, "Date from");
        LocalDate toDate;
        if (dateTo == null || dateTo.trim().isEmpty()) {
            toDate = fromDate;
        } else {
            toDate = parseIsoDate(dateTo, "Date to");
        }

        if (TYPE_FOUND.equals(this.reportType) && !toDate.equals(fromDate)) {
            throw new InvalidInputException("For FOUND reports, dateTo must equal dateFrom (" + fromDate + ").");
        }
        if (toDate.isBefore(fromDate)) {
            throw new InvalidInputException("Date to (" + toDate + ") cannot be earlier than date from (" + fromDate + ").");
        }

        this.dateFrom = fromDate.toString();
        this.dateTo = toDate.toString();
    }

    /**
     * Adds a color to the item's color array. Ignores case-insensitive duplicates.
     *
     * @param color color name (must not be null or blank)
     * @throws InvalidInputException if color is null or blank
     * @throws StorageFullException  if {@link #MAX_COLORS} capacity is reached
     */
    public void addColor(String color) throws InvalidInputException, StorageFullException {
        String trimmed = User.requireNonBlank(color, "Color");
        if (containsIgnoreCase(colors, colorCount, trimmed)) {
            return;
        }
        if (colorCount >= MAX_COLORS) {
            throw new StorageFullException("Cannot add color '" + trimmed + "': maximum capacity (" + MAX_COLORS + ") reached.");
        }
        colors[colorCount++] = trimmed;
    }

    /**
     * Adds a campus location to the item's location array.
     * FOUND reports are limited to 1 location; LOST reports may store up to {@link #MAX_LOCATIONS}.
     * Ignores case-insensitive duplicates.
     *
     * @param location campus location identifier or name (must not be null or blank)
     * @throws InvalidInputException if location is null or blank
     * @throws StorageFullException  if location capacity for this report type is reached
     */
    public void addLocation(String location) throws InvalidInputException, StorageFullException {
        String trimmed = User.requireNonBlank(location, "Location");
        if (containsIgnoreCase(locations, locationCount, trimmed)) {
            return;
        }
        int capacity = TYPE_FOUND.equals(reportType) ? 1 : MAX_LOCATIONS;
        if (locationCount >= capacity) {
            throw new StorageFullException("Cannot add location '" + trimmed + "': maximum capacity (" + capacity + ") reached for " + reportType + " item.");
        }
        locations[locationCount++] = trimmed;
    }

    /**
     * Adds a time-of-day window (e.g., {@code "Morning"}, {@code "Afternoon"}, {@code "Evening"}, {@code "Night"}).
     * Ignores case-insensitive duplicates.
     *
     * @param time time window label (must not be null or blank)
     * @throws InvalidInputException if time is null or blank
     * @throws StorageFullException  if {@link #MAX_TIMES} capacity is reached
     */
    public void addTime(String time) throws InvalidInputException, StorageFullException {
        String trimmed = User.requireNonBlank(time, "Time window");
        if (containsIgnoreCase(times, timeCount, trimmed)) {
            return;
        }
        if (timeCount >= MAX_TIMES) {
            throw new StorageFullException("Cannot add time '" + trimmed + "': maximum capacity (" + MAX_TIMES + ") reached.");
        }
        times[timeCount++] = trimmed;
    }

    /**
     * Clears all recorded colors on this item (used when updating a report).
     */
    public void clearColors() {
        for (int i = 0; i < colorCount; i++) {
            colors[i] = null;
        }
        colorCount = 0;
    }

    /**
     * Clears all recorded locations on this item (used when updating a report).
     */
    public void clearLocations() {
        for (int i = 0; i < locationCount; i++) {
            locations[i] = null;
        }
        locationCount = 0;
    }

    /**
     * Clears all recorded time windows on this item (used when updating a report).
     */
    public void clearTimes() {
        for (int i = 0; i < timeCount; i++) {
            times[i] = null;
        }
        timeCount = 0;
    }

    /**
     * Adds a photo path or asset key to the item's photo array (up to {@link #MAX_PHOTOS}).
     * Ignores exact duplicates.
     *
     * @param photoPath file path or storage key for the photo (must not be null or blank)
     * @throws InvalidInputException if photoPath is null or blank
     * @throws StorageFullException  if {@link #MAX_PHOTOS} capacity is reached
     */
    public void addPhotoPath(String photoPath) throws InvalidInputException, StorageFullException {
        String trimmed = User.requireNonBlank(photoPath, "Photo path");
        if (containsExact(photoPaths, photoCount, trimmed)) {
            return;
        }
        if (photoCount >= MAX_PHOTOS) {
            throw new StorageFullException("Cannot add photo '" + trimmed + "': maximum capacity (" + MAX_PHOTOS + ") reached.");
        }
        photoPaths[photoCount++] = trimmed;
    }

    /**
     * Records a field name that was auto-populated by AI vision analysis
     * (e.g., {@code "subCategory"}, {@code "colors"}, {@code "name"}, {@code "brand"}, {@code "description"}).
     * Ignores case-insensitive duplicates.
     *
     * @param fieldName name of the AI-suggested field (must not be null or blank)
     * @throws InvalidInputException if fieldName is null or blank
     * @throws StorageFullException  if {@link #MAX_AI_FIELDS} capacity is reached
     */
    public void addAiSuggestedField(String fieldName) throws InvalidInputException, StorageFullException {
        String trimmed = User.requireNonBlank(fieldName, "AI suggested field");
        if (containsIgnoreCase(aiSuggestedFields, aiSuggestedFieldCount, trimmed)) {
            return;
        }
        if (aiSuggestedFieldCount >= MAX_AI_FIELDS) {
            throw new StorageFullException("Cannot add AI suggested field '" + trimmed + "': maximum capacity (" + MAX_AI_FIELDS + ") reached.");
        }
        aiSuggestedFields[aiSuggestedFieldCount++] = trimmed;
    }

    /**
     * Hides a Found item ID from this Lost report's Recovery Radar matches ("Not mine").
     * Ignores duplicates.
     *
     * @param foundId the Found item report ID to hide (must not be null or blank)
     * @throws InvalidInputException if foundId is null or blank, or if called on a FOUND report
     * @throws StorageFullException  if {@link #MAX_HIDDEN_MATCHES} capacity is reached
     */
    public void hideMatchId(String foundId) throws InvalidInputException, StorageFullException {
        if (!TYPE_LOST.equals(reportType)) {
            throw new InvalidInputException("Only LOST reports can hide candidate match IDs.");
        }
        String trimmed = User.requireNonBlank(foundId, "Hidden match ID");
        if (containsExact(hiddenMatchIds, hiddenMatchCount, trimmed)) {
            return;
        }
        if (hiddenMatchCount >= MAX_HIDDEN_MATCHES) {
            throw new StorageFullException("Cannot hide match ID '" + trimmed + "': maximum capacity (" + MAX_HIDDEN_MATCHES + ") reached.");
        }
        hiddenMatchIds[hiddenMatchCount++] = trimmed;
    }

    /**
     * Restores a previously hidden Found item ID using left-shift array deletion.
     *
     * @param foundId the Found item report ID to restore (must not be null or blank)
     * @return {@code true} if the ID was found and removed, {@code false} if it was not hidden
     * @throws InvalidInputException if foundId is null or blank
     */
    public boolean restoreMatchId(String foundId) throws InvalidInputException {
        String trimmed = User.requireNonBlank(foundId, "Match ID");
        int foundIndex = -1;
        for (int i = 0; i < hiddenMatchCount; i++) {
            if (hiddenMatchIds[i].equals(trimmed)) {
                foundIndex = i;
                break;
            }
        }
        if (foundIndex == -1) {
            return false;
        }
        for (int j = foundIndex; j < hiddenMatchCount - 1; j++) {
            hiddenMatchIds[j] = hiddenMatchIds[j + 1];
        }
        hiddenMatchIds[--hiddenMatchCount] = null;
        return true;
    }

    /**
     * Checks whether a given Found item ID is currently hidden for this report.
     *
     * @param foundId Found item ID to test
     * @return {@code true} if hidden, {@code false} otherwise
     */
    public boolean isMatchHidden(String foundId) {
        if (foundId == null) {
            return false;
        }
        return containsExact(hiddenMatchIds, hiddenMatchCount, foundId.trim());
    }

    /**
     * Returns the UI-friendly capitalized display title in the format
     * {@code "[PrimaryColor] [name or subCategory]"}, omitting the prefix
     * when the primary color is {@code "Multicolour"} (or when no color is recorded).
     *
     * @return formatted display title matching the FindBack UI prototype
     */
    public String getDisplayTitle() {
        String baseLabel = !name.isEmpty() ? name : subCategory;
        if (colorCount > 0 && colors[0] != null) {
            String primaryColor = colors[0].trim();
            if (!primaryColor.isEmpty()
                    && !primaryColor.equalsIgnoreCase("Multicolour")
                    && !primaryColor.equalsIgnoreCase("Multicolor")) {
                return capitalizeFirst(primaryColor) + " " + formatBaseAfterColor(baseLabel);
            }
        }
        return capitalizeFirst(baseLabel);
    }

    private static String capitalizeFirst(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private static String formatBaseAfterColor(String baseLabel) {
        if (baseLabel == null || baseLabel.isEmpty()) {
            return "";
        }
        if (baseLabel.length() > 1
                && Character.isUpperCase(baseLabel.charAt(0))
                && Character.isUpperCase(baseLabel.charAt(1))) {
            return baseLabel;
        }
        return Character.toLowerCase(baseLabel.charAt(0)) + baseLabel.substring(1);
    }

    /**
     * Transitions an ACTIVE item report to {@link #STATUS_RECOVERED}.
     *
     * @throws InvalidInputException if the item is not currently ACTIVE
     */
    public void markRecovered() throws InvalidInputException {
        setStatus(STATUS_RECOVERED);
    }

    /**
     * Transitions an ACTIVE item report to {@link #STATUS_REMOVED} with a mandatory reason.
     *
     * @param reason reason why the report was removed (must not be null or blank)
     * @throws InvalidInputException if the item is not ACTIVE or the reason is null/blank
     */
    public void markRemoved(String reason) throws InvalidInputException {
        String validReason = User.requireNonBlank(reason, "Removed reason");
        setStatus(STATUS_REMOVED);
        this.removedReason = validReason;
    }

    /**
     * Updates the item's status while enforcing legal status transitions.
     * Only transitions from {@link #STATUS_ACTIVE} to {@link #STATUS_RECOVERED}
     * or {@link #STATUS_REMOVED} are permitted.
     *
     * @param newStatus target status value
     * @throws InvalidInputException if {@code newStatus} is unknown or the transition is illegal
     */
    public void setStatus(String newStatus) throws InvalidInputException {
        String normalized = User.requireNonBlank(newStatus, "Item status").toUpperCase();
        if (!STATUS_ACTIVE.equals(normalized)
                && !STATUS_RECOVERED.equals(normalized)
                && !STATUS_REMOVED.equals(normalized)) {
            throw new InvalidInputException("Invalid item status: '" + newStatus + "'.");
        }
        if (this.status.equals(normalized)) {
            return;
        }
        if (!STATUS_ACTIVE.equals(this.status)) {
            throw new InvalidInputException("Illegal item status transition from " + this.status + " to " + normalized + ".");
        }
        this.status = normalized;
        if (!STATUS_REMOVED.equals(normalized)) {
            this.removedReason = "";
        }
    }

    /**
     * Serializes all item fields into a single pipe-delimited record for Phase 3 File I/O.
     * Format (20 columns):
     * {@code id|reportType|ownerId|subCategory|colors|colorNotSure|name|brand|description|locations|locationNotSure|dateFrom|dateTo|times|photoPaths|aiSuggestedFields|hiddenMatchIds|status|removedReason|createdAt}
     *
     * @return pipe-delimited file record string
     */
    public String toFileRecord() {
        StringBuilder sb = new StringBuilder();
        sb.append(User.sanitize(id)).append('|');
        sb.append(User.sanitize(reportType)).append('|');
        sb.append(User.sanitize(ownerId)).append('|');
        sb.append(User.sanitize(subCategory)).append('|');
        sb.append(User.joinArray(colors, colorCount)).append('|');
        sb.append(colorNotSure).append('|');
        sb.append(User.sanitize(name)).append('|');
        sb.append(User.sanitize(brand)).append('|');
        sb.append(User.sanitize(description)).append('|');
        sb.append(User.joinArray(locations, locationCount)).append('|');
        sb.append(locationNotSure).append('|');
        sb.append(User.sanitize(dateFrom)).append('|');
        sb.append(User.sanitize(dateTo)).append('|');
        sb.append(User.joinArray(times, timeCount)).append('|');
        sb.append(User.joinArray(photoPaths, photoCount)).append('|');
        sb.append(User.joinArray(aiSuggestedFields, aiSuggestedFieldCount)).append('|');
        sb.append(User.joinArray(hiddenMatchIds, hiddenMatchCount)).append('|');
        sb.append(User.sanitize(status)).append('|');
        sb.append(User.sanitize(removedReason)).append('|');
        sb.append(createdAt);
        return sb.toString();
    }

    private static boolean containsIgnoreCase(String[] arr, int count, String target) {
        for (int i = 0; i < count; i++) {
            if (arr[i] != null && arr[i].equalsIgnoreCase(target)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsExact(String[] arr, int count, String target) {
        for (int i = 0; i < count; i++) {
            if (arr[i] != null && arr[i].equals(target)) {
                return true;
            }
        }
        return false;
    }

    private static String[] copyActiveSlice(String[] source, int count) {
        String[] copy = new String[count];
        for (int i = 0; i < count; i++) {
            copy[i] = source[i];
        }
        return copy;
    }

    // --- Getters and validated setters ---

    public String getId() {
        return id;
    }

    public String getReportType() {
        return reportType;
    }

    public String getOwnerId() {
        return ownerId;
    }

    public String getSubCategory() {
        return subCategory;
    }

    public void setSubCategory(String subCategory) throws InvalidInputException {
        this.subCategory = User.requireNonBlank(subCategory, "Sub-category");
    }

    public String[] getColors() {
        return copyActiveSlice(colors, colorCount);
    }

    public int getColorCount() {
        return colorCount;
    }

    public boolean isColorNotSure() {
        return colorNotSure;
    }

    public void setColorNotSure(boolean colorNotSure) throws InvalidInputException {
        if (colorNotSure && !TYPE_LOST.equals(reportType)) {
            throw new InvalidInputException("colorNotSure is only applicable to LOST reports.");
        }
        this.colorNotSure = colorNotSure;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = normalizeOptional(name);
    }

    public String getBrand() {
        return brand;
    }

    public void setBrand(String brand) {
        this.brand = normalizeOptional(brand);
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = normalizeOptional(description);
    }

    public String[] getLocations() {
        return copyActiveSlice(locations, locationCount);
    }

    public int getLocationCount() {
        return locationCount;
    }

    public boolean isLocationNotSure() {
        return locationNotSure;
    }

    public void setLocationNotSure(boolean locationNotSure) throws InvalidInputException {
        if (locationNotSure && !TYPE_LOST.equals(reportType)) {
            throw new InvalidInputException("locationNotSure is only applicable to LOST reports.");
        }
        this.locationNotSure = locationNotSure;
    }

    public String getDateFrom() {
        return dateFrom;
    }

    public String getDateTo() {
        return dateTo;
    }

    public String[] getTimes() {
        return copyActiveSlice(times, timeCount);
    }

    public int getTimeCount() {
        return timeCount;
    }

    public String[] getPhotoPaths() {
        return copyActiveSlice(photoPaths, photoCount);
    }

    public int getPhotoCount() {
        return photoCount;
    }

    public String[] getAiSuggestedFields() {
        return copyActiveSlice(aiSuggestedFields, aiSuggestedFieldCount);
    }

    public int getAiSuggestedFieldCount() {
        return aiSuggestedFieldCount;
    }

    public String[] getHiddenMatchIds() {
        return copyActiveSlice(hiddenMatchIds, hiddenMatchCount);
    }

    public int getHiddenMatchCount() {
        return hiddenMatchCount;
    }

    public String getStatus() {
        return status;
    }

    public String getRemovedReason() {
        return removedReason;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    @Override
    public String toString() {
        return "Item{id='" + id + "', type='" + reportType + "', title='" + getDisplayTitle()
                + "', ownerId='" + ownerId + "', status='" + status
                + "', locations=[" + User.joinArray(locations, locationCount)
                + "], dateRange=" + dateFrom + ".." + dateTo + "}";
    }
}
