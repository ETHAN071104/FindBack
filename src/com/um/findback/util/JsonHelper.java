package com.um.findback.util;

import com.um.findback.ai.AIExtractionResult;
import com.um.findback.exception.InvalidInputException;
import com.um.findback.model.Claim;
import com.um.findback.model.Item;
import com.um.findback.model.Match;
import com.um.findback.model.Student;
import com.um.findback.model.User;

/**
 * Pure-Java, zero-collection JSON serialization and parsing utility for UM FindBack.
 * Uses only plain fixed-size arrays paired with explicit integer counters.
 */
public final class JsonHelper {

    private JsonHelper() {
        // Static utility class; do not instantiate.
    }

    /**
     * Plain-array container representing a parsed flat JSON object whose values
     * may be scalars (strings, booleans, numbers, null) or string arrays.
     */
    public static class SimpleJsonObject {

        /** Maximum number of top-level keys stored per JSON object. */
        public static final int MAX_FIELDS = 32;
        /** Maximum number of elements stored per JSON array field. */
        public static final int MAX_ARRAY_ITEMS = 20;

        private final String[] keys = new String[MAX_FIELDS];
        private final String[] values = new String[MAX_FIELDS];
        private final String[][] arrayValues = new String[MAX_FIELDS][MAX_ARRAY_ITEMS];
        private final int[] arrayCounts = new int[MAX_FIELDS];
        private final boolean[] arrayFlags = new boolean[MAX_FIELDS];
        private int fieldCount = 0;

        /**
         * Stores or updates a scalar field value.
         *
         * @param key   property name
         * @param value scalar value (may be null)
         * @throws InvalidInputException if field capacity is exceeded
         */
        void putScalar(String key, String value) throws InvalidInputException {
            int idx = findOrAllocateKey(key);
            values[idx] = value;
            arrayFlags[idx] = false;
            arrayCounts[idx] = 0;
        }

        /**
         * Stores or updates an array field value.
         *
         * @param key   property name
         * @param items plain array of element strings
         * @param count active element count
         * @throws InvalidInputException if field capacity is exceeded
         */
        void putArray(String key, String[] items, int count) throws InvalidInputException {
            int idx = findOrAllocateKey(key);
            values[idx] = null;
            arrayFlags[idx] = true;
            int limit = count < MAX_ARRAY_ITEMS ? count : MAX_ARRAY_ITEMS;
            for (int i = 0; i < limit; i++) {
                arrayValues[idx][i] = items[i];
            }
            arrayCounts[idx] = limit;
        }

        private int findOrAllocateKey(String key) throws InvalidInputException {
            int existing = indexOfKey(key);
            if (existing != -1) {
                return existing;
            }
            if (fieldCount >= MAX_FIELDS) {
                throw new InvalidInputException("JSON object exceeds maximum supported field count (" + MAX_FIELDS + ").");
            }
            int idx = fieldCount++;
            keys[idx] = key;
            return idx;
        }

        private int indexOfKey(String key) {
            if (key == null) {
                return -1;
            }
            for (int i = 0; i < fieldCount; i++) {
                if (keys[i].equals(key)) {
                    return i;
                }
            }
            return -1;
        }

        /**
         * Checks whether the parsed JSON object contains the specified key.
         *
         * @param key property name
         * @return {@code true} if present, {@code false} otherwise
         */
        public boolean hasKey(String key) {
            return indexOfKey(key) != -1;
        }

        /**
         * Returns the string value for {@code key}, or {@code defaultVal} if absent or null.
         *
         * @param key        property name
         * @param defaultVal fallback value
         * @return field value or fallback
         */
        public String getString(String key, String defaultVal) {
            int idx = indexOfKey(key);
            if (idx == -1 || arrayFlags[idx] || values[idx] == null) {
                return defaultVal;
            }
            return values[idx];
        }

        /**
         * Returns the boolean value for {@code key}, or {@code defaultVal} if absent or non-boolean.
         *
         * @param key        property name
         * @param defaultVal fallback value
         * @return parsed boolean or fallback
         */
        public boolean getBoolean(String key, boolean defaultVal) {
            int idx = indexOfKey(key);
            if (idx == -1 || arrayFlags[idx] || values[idx] == null) {
                return defaultVal;
            }
            String v = values[idx].trim();
            if ("true".equalsIgnoreCase(v)) {
                return true;
            }
            if ("false".equalsIgnoreCase(v)) {
                return false;
            }
            return defaultVal;
        }

        /**
         * Returns the integer value for {@code key}, or {@code defaultVal} if absent or non-integer.
         *
         * @param key        property name
         * @param defaultVal fallback value
         * @return parsed integer or fallback
         */
        public int getInt(String key, int defaultVal) {
            int idx = indexOfKey(key);
            if (idx == -1 || arrayFlags[idx] || values[idx] == null) {
                return defaultVal;
            }
            try {
                return Integer.parseInt(values[idx].trim());
            } catch (NumberFormatException e) {
                return defaultVal;
            }
        }

        /**
         * Returns a tightly sized plain {@code String[]} copy for an array field
         * (empty array if the key is missing or not an array).
         *
         * @param key property name
         * @return trimmed {@code String[]}
         */
        public String[] getStringArray(String key) {
            int idx = indexOfKey(key);
            if (idx == -1 || !arrayFlags[idx]) {
                return new String[0];
            }
            int count = arrayCounts[idx];
            String[] copy = new String[count];
            for (int i = 0; i < count; i++) {
                copy[i] = arrayValues[idx][i];
            }
            return copy;
        }

        /**
         * Returns the number of elements stored in the specified array field.
         *
         * @param key property name
         * @return element count, or {@code 0} if absent/not an array
         */
        public int getStringArrayCount(String key) {
            int idx = indexOfKey(key);
            if (idx == -1 || !arrayFlags[idx]) {
                return 0;
            }
            return arrayCounts[idx];
        }

        /**
         * Returns the number of parsed top-level fields.
         *
         * @return field count
         */
        public int getFieldCount() {
            return fieldCount;
        }
    }

    // -------------------------------------------------------------------------
    // Serialization Helpers
    // -------------------------------------------------------------------------

    /**
     * Escapes special characters ({@code "}, {@code \}, {@code \n}, {@code \r}, {@code \t},
     * and control characters) for safe inclusion inside a JSON string literal.
     *
     * @param s raw string
     * @return JSON-escaped string (empty string if {@code s} is null)
     */
    public static String escape(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            switch (ch) {
                case '"':
                    sb.append("\\\"");
                    break;
                case '\\':
                    sb.append("\\\\");
                    break;
                case '\b':
                    sb.append("\\b");
                    break;
                case '\f':
                    sb.append("\\f");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                default:
                    if (ch < 0x20) {
                        String hex = Integer.toHexString(ch);
                        sb.append("\\u");
                        for (int p = hex.length(); p < 4; p++) {
                            sb.append('0');
                        }
                        sb.append(hex);
                    } else {
                        sb.append(ch);
                    }
                    break;
            }
        }
        return sb.toString();
    }

    /**
     * Quotes and escapes a string as a JSON literal, returning {@code "null"} if {@code s} is null.
     *
     * @param s raw string (may be null)
     * @return JSON string literal or {@code "null"}
     */
    public static String quote(String s) {
        if (s == null) {
            return "null";
        }
        return "\"" + escape(s) + "\"";
    }

    /**
     * Serializes the active prefix of a plain {@code String[]} into a JSON string array.
     *
     * @param arr   plain string array
     * @param count number of populated elements
     * @return JSON array literal such as {@code ["Black","Blue"]}
     */
    public static String stringArrayToJson(String[] arr, int count) {
        if (arr == null || count <= 0) {
            return "[]";
        }
        int limit = count < arr.length ? count : arr.length;
        StringBuilder sb = new StringBuilder();
        sb.append('[');
        for (int i = 0; i < limit; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(quote(arr[i]));
        }
        sb.append(']');
        return sb.toString();
    }

    /**
     * Serializes a {@link User} ({@link Student} or {@link com.um.findback.model.Admin}) to JSON.
     *
     * @param u user instance
     * @return JSON object string
     */
    public static String userToJson(User u) {
        if (u == null) {
            return "null";
        }
        String email = (u instanceof Student) ? ((Student) u).getEmail() : "";
        StringBuilder sb = new StringBuilder();
        sb.append('{');
        sb.append("\"userId\":").append(quote(u.getUserId())).append(',');
        sb.append("\"name\":").append(quote(u.getName())).append(',');
        sb.append("\"role\":").append(quote(u.getRole())).append(',');
        sb.append("\"email\":").append(quote(email)).append(',');
        sb.append("\"canModerateClaims\":").append(u.canModerateClaims()).append(',');
        sb.append("\"canTakeDownReports\":").append(u.canTakeDownReports());
        sb.append('}');
        return sb.toString();
    }

    /**
     * Serializes an {@link Item} report to JSON, optionally masking private FOUND item
     * descriptions for public Browse and Recovery Radar endpoints.
     *
     * @param item               item report to serialize
     * @param maskPrivateDetails if {@code true} and the item is FOUND, omits its private {@code description}
     * @return JSON object string
     */
    public static String itemToJson(Item item, boolean maskPrivateDetails) {
        if (item == null) {
            return "null";
        }
        String[] colors = item.getColors();
        String[] locations = item.getLocations();
        String[] locationNames = new String[locations.length];
        for (int i = 0; i < locations.length; i++) {
            locationNames[i] = CampusCatalog.getLocationName(locations[i]);
        }
        String[] times = item.getTimes();
        String[] photos = item.getPhotoPaths();
        String[] aiFields = item.getAiSuggestedFields();
        String[] hidden = item.getHiddenMatchIds();

        String group = CampusCatalog.getGroupForSubCategory(item.getSubCategory());
        String desc = (maskPrivateDetails && Item.TYPE_FOUND.equals(item.getReportType()))
                ? ""
                : item.getDescription();

        StringBuilder sb = new StringBuilder();
        sb.append('{');
        sb.append("\"id\":").append(quote(item.getId())).append(',');
        sb.append("\"reportType\":").append(quote(item.getReportType())).append(',');
        sb.append("\"ownerId\":").append(quote(item.getOwnerId())).append(',');
        sb.append("\"subCategory\":").append(quote(item.getSubCategory())).append(',');
        sb.append("\"categoryGroup\":").append(quote(group == null ? "Other" : group)).append(',');
        sb.append("\"displayTitle\":").append(quote(item.getDisplayTitle())).append(',');
        sb.append("\"colors\":").append(stringArrayToJson(colors, colors.length)).append(',');
        sb.append("\"colorNotSure\":").append(item.isColorNotSure()).append(',');
        sb.append("\"name\":").append(quote(item.getName())).append(',');
        sb.append("\"brand\":").append(quote(item.getBrand())).append(',');
        sb.append("\"description\":").append(quote(desc)).append(',');
        sb.append("\"locations\":").append(stringArrayToJson(locations, locations.length)).append(',');
        sb.append("\"locationNames\":").append(stringArrayToJson(locationNames, locationNames.length)).append(',');
        sb.append("\"locationNotSure\":").append(item.isLocationNotSure()).append(',');
        sb.append("\"dateFrom\":").append(quote(item.getDateFrom())).append(',');
        sb.append("\"dateTo\":").append(quote(item.getDateTo())).append(',');
        sb.append("\"times\":").append(stringArrayToJson(times, times.length)).append(',');
        sb.append("\"photoPaths\":").append(stringArrayToJson(photos, photos.length)).append(',');
        sb.append("\"aiSuggestedFields\":").append(stringArrayToJson(aiFields, aiFields.length)).append(',');
        sb.append("\"hiddenMatchIds\":").append(stringArrayToJson(hidden, hidden.length)).append(',');
        sb.append("\"status\":").append(quote(item.getStatus())).append(',');
        sb.append("\"removedReason\":").append(quote(item.getRemovedReason())).append(',');
        sb.append("\"createdAt\":").append(item.getCreatedAt());
        sb.append('}');
        return sb.toString();
    }

    /**
     * Serializes a {@link Claim} record to JSON.
     *
     * @param c claim instance
     * @return JSON object string
     */
    public static String claimToJson(Claim c) {
        if (c == null) {
            return "null";
        }
        String[] marks = c.getMarks();
        String propLocName = c.getProposalLocation().isEmpty()
                ? ""
                : CampusCatalog.getLocationName(c.getProposalLocation());

        StringBuilder sb = new StringBuilder();
        sb.append('{');
        sb.append("\"id\":").append(quote(c.getId())).append(',');
        sb.append("\"foundId\":").append(quote(c.getFoundId())).append(',');
        sb.append("\"lostId\":").append(quote(c.getLostId())).append(',');
        sb.append("\"claimantId\":").append(quote(c.getClaimantId())).append(',');
        sb.append("\"marks\":").append(stringArrayToJson(marks, marks.length)).append(',');
        sb.append("\"noMarks\":").append(c.isNoMarks()).append(',');
        sb.append("\"evidenceText\":").append(quote(c.getEvidenceText())).append(',');
        sb.append("\"proofPhotoPath\":").append(quote(c.getProofPhotoPath())).append(',');
        sb.append("\"status\":").append(quote(c.getStatus())).append(',');
        sb.append("\"rejectReason\":").append(quote(c.getRejectReason())).append(',');
        sb.append("\"rejectNote\":").append(quote(c.getRejectNote())).append(',');
        sb.append("\"handoverCode\":").append(quote(c.getHandoverCode())).append(',');
        sb.append("\"proposalLocation\":").append(quote(c.getProposalLocation())).append(',');
        sb.append("\"proposalLocationName\":").append(quote(propLocName)).append(',');
        sb.append("\"proposalDate\":").append(quote(c.getProposalDate())).append(',');
        sb.append("\"proposalTime\":").append(quote(c.getProposalTime())).append(',');
        sb.append("\"proposalBy\":").append(quote(c.getProposalBy())).append(',');
        sb.append("\"proposalConfirmed\":").append(c.isProposalConfirmed()).append(',');
        sb.append("\"collectedLocation\":").append(quote(c.getCollectedLocation())).append(',');
        sb.append("\"thanksMessage\":").append(quote(c.getThanksMessage())).append(',');
        sb.append("\"createdAt\":").append(c.getCreatedAt()).append(',');
        sb.append("\"approvedAt\":").append(c.getApprovedAt()).append(',');
        sb.append("\"completedAt\":").append(c.getCompletedAt()).append(',');
        sb.append("\"lastActivityAt\":").append(c.getLastActivityAt());
        sb.append('}');
        return sb.toString();
    }

    /**
     * Serializes a Recovery Radar {@link Match} along with a masked summary of its matched Found item.
     *
     * @param m         match candidate
     * @param foundItem corresponding Found item (serialized with private description masked)
     * @return JSON object string
     */
    public static String matchToJson(Match m, Item foundItem) {
        if (m == null) {
            return "null";
        }
        String[] reasons = m.getReasons();
        StringBuilder sb = new StringBuilder();
        sb.append('{');
        sb.append("\"lostItemId\":").append(quote(m.getLostItemId())).append(',');
        sb.append("\"foundItemId\":").append(quote(m.getFoundItemId())).append(',');
        sb.append("\"scorePercent\":").append(m.getScorePercent()).append(',');
        sb.append("\"matchLabel\":").append(quote(m.getMatchLabel())).append(',');
        sb.append("\"reasons\":").append(stringArrayToJson(reasons, reasons.length)).append(',');
        sb.append("\"foundItem\":").append(itemToJson(foundItem, true));
        sb.append('}');
        return sb.toString();
    }

    /**
     * Serializes an {@link AIExtractionResult} into JSON.
     *
     * @param res extraction result
     * @return JSON object string
     */
    public static String extractionToJson(AIExtractionResult res) {
        if (res == null) {
            return "null";
        }
        String[] colors = res.getColors();
        String locName = res.getLocationId().isEmpty()
                ? ""
                : CampusCatalog.getLocationName(res.getLocationId());

        StringBuilder sb = new StringBuilder();
        sb.append('{');
        sb.append("\"subCategory\":").append(quote(res.getSubCategory())).append(',');
        sb.append("\"colors\":").append(stringArrayToJson(colors, colors.length)).append(',');
        sb.append("\"locationId\":").append(quote(res.getLocationId())).append(',');
        sb.append("\"locationName\":").append(quote(locName)).append(',');
        sb.append("\"name\":").append(quote(res.getName())).append(',');
        sb.append("\"brand\":").append(quote(res.getBrand())).append(',');
        sb.append("\"description\":").append(quote(res.getDescription())).append(',');
        sb.append("\"keyword\":").append(quote(res.getKeyword())).append(',');
        sb.append("\"usedFallback\":").append(res.isUsedFallback());
        sb.append('}');
        return sb.toString();
    }

    /**
     * Serializes an API error response into a uniform JSON object.
     *
     * @param message   human-readable error message
     * @param errorType exception or error category name
     * @return JSON object string
     */
    public static String errorToJson(String message, String errorType) {
        return "{\"error\":" + quote(message == null ? "Unknown error" : message)
                + ",\"type\":" + quote(errorType == null ? "Error" : errorType) + "}";
    }

    // -------------------------------------------------------------------------
    // Parsing Helpers (Plain-Array Recursive-Descent Scanner)
    // -------------------------------------------------------------------------

    /**
     * Parses a JSON object payload into a {@link SimpleJsonObject}.
     * Properly handles escaped quotes/colons/commas inside strings, primitive booleans/numbers/null,
     * and string/primitive arrays such as {@code ["Black","Blue"]}.
     *
     * @param jsonBody raw JSON object text
     * @return parsed {@link SimpleJsonObject}
     * @throws InvalidInputException if the JSON body is blank, malformed, or exceeds capacity
     */
    public static SimpleJsonObject parseObject(String jsonBody) throws InvalidInputException {
        if (jsonBody == null || jsonBody.trim().isEmpty()) {
            throw new InvalidInputException("Request JSON body must not be empty.");
        }
        ParserCursor cursor = new ParserCursor(jsonBody);
        cursor.skipWhitespace();
        if (!cursor.consume('{')) {
            throw new InvalidInputException("Expected JSON object starting with '{'.");
        }

        SimpleJsonObject obj = new SimpleJsonObject();
        cursor.skipWhitespace();
        if (cursor.consume('}')) {
            return obj;
        }

        while (true) {
            cursor.skipWhitespace();
            String key = cursor.readString();
            cursor.skipWhitespace();
            if (!cursor.consume(':')) {
                throw new InvalidInputException("Expected ':' after JSON key '" + key + "'.");
            }
            cursor.skipWhitespace();

            char next = cursor.peek();
            if (next == '"') {
                obj.putScalar(key, cursor.readString());
            } else if (next == '[') {
                String[] temp = new String[SimpleJsonObject.MAX_ARRAY_ITEMS];
                int count = cursor.readArray(temp);
                obj.putArray(key, temp, count);
            } else if (next == '{') {
                // Capture nested object raw text cleanly without failing flat parsing
                String rawNested = cursor.readRawNestedObject();
                obj.putScalar(key, rawNested);
            } else {
                String primitive = cursor.readPrimitive();
                if ("null".equals(primitive)) {
                    obj.putScalar(key, null);
                } else {
                    obj.putScalar(key, primitive);
                }
            }

            cursor.skipWhitespace();
            if (cursor.consume(',')) {
                continue;
            }
            if (cursor.consume('}')) {
                break;
            }
            throw new InvalidInputException("Expected ',' or '}' in JSON object near position " + cursor.pos + ".");
        }

        return obj;
    }

    private static final class ParserCursor {
        private final String src;
        private final int len;
        private int pos = 0;

        ParserCursor(String src) {
            this.src = src;
            this.len = src.length();
        }

        void skipWhitespace() {
            while (pos < len) {
                char ch = src.charAt(pos);
                if (ch == ' ' || ch == '\t' || ch == '\r' || ch == '\n') {
                    pos++;
                } else {
                    break;
                }
            }
        }

        char peek() throws InvalidInputException {
            if (pos >= len) {
                throw new InvalidInputException("Unexpected end of JSON input.");
            }
            return src.charAt(pos);
        }

        boolean consume(char expected) {
            if (pos < len && src.charAt(pos) == expected) {
                pos++;
                return true;
            }
            return false;
        }

        String readString() throws InvalidInputException {
            if (!consume('"')) {
                throw new InvalidInputException("Expected '\"' at JSON position " + pos + ".");
            }
            StringBuilder sb = new StringBuilder();
            while (pos < len) {
                char ch = src.charAt(pos++);
                if (ch == '"') {
                    return sb.toString();
                }
                if (ch == '\\') {
                    if (pos >= len) {
                        throw new InvalidInputException("Unterminated escape sequence in JSON string.");
                    }
                    char esc = src.charAt(pos++);
                    switch (esc) {
                        case '"':
                            sb.append('"');
                            break;
                        case '\\':
                            sb.append('\\');
                            break;
                        case '/':
                            sb.append('/');
                            break;
                        case 'b':
                            sb.append('\b');
                            break;
                        case 'f':
                            sb.append('\f');
                            break;
                        case 'n':
                            sb.append('\n');
                            break;
                        case 'r':
                            sb.append('\r');
                            break;
                        case 't':
                            sb.append('\t');
                            break;
                        case 'u':
                            if (pos + 4 > len) {
                                throw new InvalidInputException("Incomplete \\uXXXX escape in JSON string.");
                            }
                            String hex = src.substring(pos, pos + 4);
                            try {
                                sb.append((char) Integer.parseInt(hex, 16));
                            } catch (NumberFormatException e) {
                                throw new InvalidInputException("Invalid \\uXXXX escape in JSON string: " + hex, e);
                            }
                            pos += 4;
                            break;
                        default:
                            sb.append(esc);
                            break;
                    }
                } else {
                    sb.append(ch);
                }
            }
            throw new InvalidInputException("Unterminated JSON string literal.");
        }

        int readArray(String[] target) throws InvalidInputException {
            if (!consume('[')) {
                throw new InvalidInputException("Expected '[' at JSON position " + pos + ".");
            }
            int count = 0;
            skipWhitespace();
            if (consume(']')) {
                return 0;
            }
            while (true) {
                skipWhitespace();
                char next = peek();
                String element;
                if (next == '"') {
                    element = readString();
                } else if (next == '{') {
                    element = readRawNestedObject();
                } else if (next == '[') {
                    element = readRawNestedArray();
                } else {
                    String prim = readPrimitive();
                    element = "null".equals(prim) ? "" : prim;
                }
                if (count < target.length) {
                    target[count++] = element;
                }
                skipWhitespace();
                if (consume(',')) {
                    continue;
                }
                if (consume(']')) {
                    break;
                }
                throw new InvalidInputException("Expected ',' or ']' in JSON array near position " + pos + ".");
            }
            return count;
        }

        String readPrimitive() throws InvalidInputException {
            int start = pos;
            while (pos < len) {
                char ch = src.charAt(pos);
                if (ch == ',' || ch == '}' || ch == ']' || ch == ' ' || ch == '\t' || ch == '\r' || ch == '\n') {
                    break;
                }
                pos++;
            }
            if (pos == start) {
                throw new InvalidInputException("Missing JSON value at position " + pos + ".");
            }
            return src.substring(start, pos);
        }

        String readRawNestedObject() throws InvalidInputException {
            return readBalancedBlock('{', '}');
        }

        String readRawNestedArray() throws InvalidInputException {
            return readBalancedBlock('[', ']');
        }

        private String readBalancedBlock(char open, char close) throws InvalidInputException {
            int start = pos;
            int depth = 0;
            boolean inString = false;
            while (pos < len) {
                char ch = src.charAt(pos++);
                if (inString) {
                    if (ch == '\\' && pos < len) {
                        pos++;
                    } else if (ch == '"') {
                        inString = false;
                    }
                } else {
                    if (ch == '"') {
                        inString = true;
                    } else if (ch == open) {
                        depth++;
                    } else if (ch == close) {
                        depth--;
                        if (depth == 0) {
                            return src.substring(start, pos);
                        }
                    }
                }
            }
            throw new InvalidInputException("Unterminated nested JSON block starting at position " + start + ".");
        }
    }
}
