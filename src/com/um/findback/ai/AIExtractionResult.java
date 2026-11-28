package com.um.findback.ai;

/**
 * Plain-array data transfer object holding structured item attributes extracted
 * either by Gemini AI (vision/text) or by the rule-based Java fallback parser.
 */
public class AIExtractionResult {

    /** Maximum number of colors stored in an extraction result (matches UI palette). */
    public static final int MAX_COLORS = 14;

    /** Canonical UI color names accepted by UM FindBack. */
    public static final String[] VALID_UI_COLORS = {
        "Black", "White", "Grey", "Silver", "Gold", "Blue", "Red",
        "Green", "Yellow", "Orange", "Pink", "Purple", "Brown", "Multicolour"
    };

    private String subCategory = "";
    private String[] colors = new String[MAX_COLORS];
    private int colorCount = 0;
    private String locationId = "";
    private String name = "";
    private String brand = "";
    private String description = "";
    private String keyword = "";
    private boolean usedFallback = false;
    private String rawResponse = "";

    /**
     * Normalizes a candidate color string to its canonical UI color name if valid.
     * Supports common spelling variants ({@code "Gray"} -> {@code "Grey"},
     * {@code "Multicolor"} -> {@code "Multicolour"}).
     *
     * @param color candidate color label
     * @return canonical UI color name, or {@code null} if unrecognized
     */
    public static String normalizeValidColor(String color) {
        if (color == null || color.trim().isEmpty()) {
            return null;
        }
        String trimmed = color.trim();
        if (trimmed.equalsIgnoreCase("Gray")) {
            return "Grey";
        }
        if (trimmed.equalsIgnoreCase("Multicolor")
                || trimmed.equalsIgnoreCase("Multi-color")
                || trimmed.equalsIgnoreCase("Multi-colour")) {
            return "Multicolour";
        }
        for (int i = 0; i < VALID_UI_COLORS.length; i++) {
            if (VALID_UI_COLORS[i].equalsIgnoreCase(trimmed)) {
                return VALID_UI_COLORS[i];
            }
        }
        return null;
    }

    /**
     * Adds a color to this extraction result if it is a valid UI color and not already present.
     *
     * @param color candidate color name
     * @return {@code true} if the color was valid and added, {@code false} otherwise
     */
    public boolean addColor(String color) {
        String canonical = normalizeValidColor(color);
        if (canonical == null || colorCount >= MAX_COLORS) {
            return false;
        }
        for (int i = 0; i < colorCount; i++) {
            if (colors[i].equalsIgnoreCase(canonical)) {
                return false;
            }
        }
        colors[colorCount++] = canonical;
        return true;
    }

    /**
     * Returns a tightly sized plain array copy of extracted valid UI colors.
     *
     * @return plain {@code String[]} of length {@code colorCount}
     */
    public String[] getColors() {
        String[] copy = new String[colorCount];
        for (int i = 0; i < colorCount; i++) {
            copy[i] = colors[i];
        }
        return copy;
    }

    public int getColorCount() {
        return colorCount;
    }

    public String getSubCategory() {
        return subCategory;
    }

    public void setSubCategory(String subCategory) {
        this.subCategory = normalizeOptional(subCategory);
    }

    public String getLocationId() {
        return locationId;
    }

    public void setLocationId(String locationId) {
        this.locationId = normalizeOptional(locationId);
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

    public String getKeyword() {
        return keyword;
    }

    public void setKeyword(String keyword) {
        this.keyword = normalizeOptional(keyword);
    }

    public boolean isUsedFallback() {
        return usedFallback;
    }

    public void setUsedFallback(boolean usedFallback) {
        this.usedFallback = usedFallback;
    }

    public String getRawResponse() {
        return rawResponse;
    }

    public void setRawResponse(String rawResponse) {
        this.rawResponse = rawResponse == null ? "" : rawResponse;
    }

    private static String normalizeOptional(String value) {
        return value == null ? "" : value.trim();
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        sb.append("AIExtractionResult{subCategory='").append(subCategory)
                .append("', colors=[");
        for (int i = 0; i < colorCount; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(colors[i]);
        }
        sb.append("], locationId='").append(locationId)
                .append("', name='").append(name)
                .append("', brand='").append(brand)
                .append("', keyword='").append(keyword)
                .append("', description='").append(description)
                .append("', usedFallback=").append(usedFallback).append('}');
        return sb.toString();
    }
}
