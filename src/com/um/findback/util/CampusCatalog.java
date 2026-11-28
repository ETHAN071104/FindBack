package com.um.findback.util;

/**
 * Pure-Java static reference catalog for Universiti Malaya campus locations,
 * zones, location aliases, and item category groupings.
 * Backed solely by plain 2D {@code String[][]} arrays.
 */
public final class CampusCatalog {

    /**
     * Category groups and their valid sub-categories.
     * Each row stores {@code {groupName, subCategory1, subCategory2, ...}}.
     */
    private static final String[][] CATEGORY_GROUPS = {
        {"Electronics", "Phone", "Laptop or tablet", "Earphones", "Charger or cable", "Power bank", "Calculator"},
        {"Personal items", "Wallet", "Keys", "Glasses", "Watch or jewellery", "Water bottle", "Umbrella"},
        {"Cards and documents", "Student card", "Other cards", "Documents"},
        {"Bags and clothing", "Bag", "Clothing", "Shoes"},
        {"Books and stationery", "Books or notes", "Stationery"},
        {"Other", "Other"}
    };

    /**
     * UM campus locations stored as {@code {locationId, canonicalName, zone}}.
     */
    private static final String[][] LOCATIONS = {
        {"main-library", "Main Library", "library"},
        {"library-entrance", "Library entrance", "library"},
        {"library-cafe", "Library café", "library"},
        {"fsktm", "FSKTM", "faculty"},
        {"engineering", "Faculty of Engineering", "faculty"},
        {"business", "Faculty of Business and Economics", "faculty"},
        {"dtc", "Dewan Tunku Canselor", "central"},
        {"central-bus", "Central bus stop", "central"},
        {"student-centre", "Student centre", "central"},
        {"kk8", "Residential College 8", "colleges"},
        {"kk12", "Residential College 12", "colleges"},
        {"sports", "Sports centre", "sports"}
    };

    /**
     * Common campus aliases mapped to canonical location IDs as {@code {alias, locationId}}.
     */
    private static final String[][] LOCATION_ALIASES = {
        {"main lib", "main-library"},
        {"um library", "main-library"},
        {"perpustakaan utama", "main-library"},
        {"library", "main-library"},
        {"lib entrance", "library-entrance"},
        {"library lobby", "library-entrance"},
        {"library cafe", "library-cafe"},
        {"lib cafe", "library-cafe"},
        {"lib café", "library-cafe"},
        {"mm5", "fsktm"},
        {"fcsit", "fsktm"},
        {"faculty of computer science", "fsktm"},
        {"block a", "fsktm"},
        {"block b", "fsktm"},
        {"dk1", "fsktm"},
        {"dk2", "fsktm"},
        {"fk", "engineering"},
        {"eng", "engineering"},
        {"engineering faculty", "engineering"},
        {"fpe", "business"},
        {"fbe", "business"},
        {"business faculty", "business"},
        {"economics", "business"},
        {"great hall", "dtc"},
        {"bus stop", "central-bus"},
        {"um central bus", "central-bus"},
        {"bus hub", "central-bus"},
        {"student center", "student-centre"},
        {"perdanasiswa", "student-centre"},
        {"kompleks perdanasiswa", "student-centre"},
        {"kp", "student-centre"},
        {"college 8", "kk8"},
        {"kolej kediaman 8", "kk8"},
        {"8th college", "kk8"},
        {"kinabalu", "kk8"},
        {"college 12", "kk12"},
        {"kolej kediaman 12", "kk12"},
        {"12th college", "kk12"},
        {"raja dr nazrin shah", "kk12"},
        {"sports center", "sports"},
        {"pusat sukan", "sports"},
        {"stadium", "sports"},
        {"gym", "sports"}
    };

    private CampusCatalog() {
        // Static utility class; do not instantiate.
    }

    /**
     * Returns the parent category group for a given sub-category (case-insensitive).
     *
     * @param subCategory sub-category label (e.g., {@code "Calculator"})
     * @return parent group name (e.g., {@code "Electronics"}), or {@code null} if unknown
     */
    public static String getGroupForSubCategory(String subCategory) {
        if (subCategory == null || subCategory.trim().isEmpty()) {
            return null;
        }
        String target = subCategory.trim();
        for (int i = 0; i < CATEGORY_GROUPS.length; i++) {
            String group = CATEGORY_GROUPS[i][0];
            for (int j = 1; j < CATEGORY_GROUPS[i].length; j++) {
                if (CATEGORY_GROUPS[i][j].equalsIgnoreCase(target)) {
                    return group;
                }
            }
        }
        return null;
    }

    /**
     * Checks whether the given sub-category exists in the campus item catalog.
     *
     * @param subCategory sub-category label to validate
     * @return {@code true} if valid, {@code false} otherwise
     */
    public static boolean isValidSubCategory(String subCategory) {
        return getGroupForSubCategory(subCategory) != null;
    }

    /**
     * Checks whether the given name matches a valid top-level category group.
     *
     * @param groupName category group name
     * @return {@code true} if valid, {@code false} otherwise
     */
    public static boolean isValidGroup(String groupName) {
        if (groupName == null || groupName.trim().isEmpty()) {
            return false;
        }
        String target = groupName.trim();
        for (int i = 0; i < CATEGORY_GROUPS.length; i++) {
            if (CATEGORY_GROUPS[i][0].equalsIgnoreCase(target)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns all top-level category group names in catalog order.
     *
     * @return plain {@code String[]} of category group names
     */
    public static String[] getAllGroupNames() {
        String[] groups = new String[CATEGORY_GROUPS.length];
        for (int i = 0; i < CATEGORY_GROUPS.length; i++) {
            groups[i] = CATEGORY_GROUPS[i][0];
        }
        return groups;
    }

    /**
     * Returns all sub-categories belonging to a specific category group.
     *
     * @param groupName category group name
     * @return plain {@code String[]} of sub-categories (empty array if group not found)
     */
    public static String[] getSubCategoriesForGroup(String groupName) {
        if (groupName == null || groupName.trim().isEmpty()) {
            return new String[0];
        }
        String target = groupName.trim();
        for (int i = 0; i < CATEGORY_GROUPS.length; i++) {
            if (CATEGORY_GROUPS[i][0].equalsIgnoreCase(target)) {
                int count = CATEGORY_GROUPS[i].length - 1;
                String[] subCats = new String[count];
                for (int j = 0; j < count; j++) {
                    subCats[j] = CATEGORY_GROUPS[i][j + 1];
                }
                return subCats;
            }
        }
        return new String[0];
    }

    /**
     * Returns the human-readable canonical display name for a campus location ID.
     *
     * @param locId location ID (e.g., {@code "fsktm"})
     * @return canonical name (e.g., {@code "FSKTM"}), or the trimmed input if unknown
     */
    public static String getLocationName(String locId) {
        if (locId == null || locId.trim().isEmpty()) {
            return "";
        }
        String target = locId.trim();
        for (int i = 0; i < LOCATIONS.length; i++) {
            if (LOCATIONS[i][0].equalsIgnoreCase(target)) {
                return LOCATIONS[i][1];
            }
        }
        return target;
    }

    /**
     * Returns the campus zone for a given location ID (or resolvable alias).
     *
     * @param locId location ID or alias
     * @return zone identifier (e.g., {@code "library"}, {@code "faculty"}, {@code "central"},
     *         {@code "colleges"}, {@code "sports"}), or {@code null} if unknown
     */
    public static String getZoneForLocation(String locId) {
        String resolved = resolveLocationId(locId);
        if (resolved == null) {
            return null;
        }
        for (int i = 0; i < LOCATIONS.length; i++) {
            if (LOCATIONS[i][0].equals(resolved)) {
                return LOCATIONS[i][2];
            }
        }
        return null;
    }

    /**
     * Resolves a location ID, canonical name, or common campus alias (case-insensitive)
     * into its canonical location ID (e.g., {@code "MM5"} -> {@code "fsktm"},
     * {@code "Main Lib"} -> {@code "main-library"}, {@code "College 12"} -> {@code "kk12"}).
     *
     * @param inputOrAlias user input, location ID, canonical name, or alias
     * @return canonical location ID, or {@code null} if no match is found
     */
    public static String resolveLocationId(String inputOrAlias) {
        if (inputOrAlias == null || inputOrAlias.trim().isEmpty()) {
            return null;
        }
        String target = inputOrAlias.trim();

        // 1. Direct match against canonical location IDs and canonical names
        for (int i = 0; i < LOCATIONS.length; i++) {
            if (LOCATIONS[i][0].equalsIgnoreCase(target) || LOCATIONS[i][1].equalsIgnoreCase(target)) {
                return LOCATIONS[i][0];
            }
        }

        // 2. Match against known campus aliases
        for (int i = 0; i < LOCATION_ALIASES.length; i++) {
            if (LOCATION_ALIASES[i][0].equalsIgnoreCase(target)) {
                return LOCATION_ALIASES[i][1];
            }
        }

        return null;
    }

    /**
     * Checks whether the given string is a valid canonical location ID.
     *
     * @param locId candidate location ID
     * @return {@code true} if it matches a canonical location ID, {@code false} otherwise
     */
    public static boolean isValidLocationId(String locId) {
        if (locId == null || locId.trim().isEmpty()) {
            return false;
        }
        String target = locId.trim();
        for (int i = 0; i < LOCATIONS.length; i++) {
            if (LOCATIONS[i][0].equalsIgnoreCase(target)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns all canonical campus location IDs in catalog order.
     *
     * @return plain {@code String[]} of location IDs
     */
    public static String[] getAllLocationIds() {
        String[] ids = new String[LOCATIONS.length];
        for (int i = 0; i < LOCATIONS.length; i++) {
            ids[i] = LOCATIONS[i][0];
        }
        return ids;
    }
}
