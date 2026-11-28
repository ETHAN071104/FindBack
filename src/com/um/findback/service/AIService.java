package com.um.findback.service;

import com.um.findback.ai.AIExtractionResult;
import com.um.findback.ai.AIHelper;
import com.um.findback.ai.SearchOutcome;
import com.um.findback.exception.AIServiceException;
import com.um.findback.model.Item;
import com.um.findback.persistence.FileManager;
import com.um.findback.util.Base64Codec;
import com.um.findback.util.CampusCatalog;

import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * High-level AI service for UM FindBack providing Base64 image upload persistence,
 * Gemini Vision photo recognition (auto-filling Found item forms), and natural-language
 * Found item search with an automatic pure-Java rule-based fallback.
 */
public class AIService {

    private static final int MAX_QUERY_TOKENS = 64;

    /**
     * Synonym mappings for rule-based fallback extraction: {@code {phraseOrWord, validSubCategory}}.
     * Multi-word entries appear before single-word entries to prioritize more specific matches.
     */
    private static final String[][] SUBCATEGORY_SYNONYMS = {
        {"water bottle", "Water bottle"},
        {"power bank", "Power bank"},
        {"student card", "Student card"},
        {"matric card", "Student card"},
        {"id card", "Student card"},
        {"pencil case", "Bag"},
        {"laptop", "Laptop or tablet"},
        {"macbook", "Laptop or tablet"},
        {"tablet", "Laptop or tablet"},
        {"ipad", "Laptop or tablet"},
        {"bottle", "Water bottle"},
        {"tumbler", "Water bottle"},
        {"flask", "Water bottle"},
        {"thermos", "Water bottle"},
        {"airpods", "Earphones"},
        {"earbuds", "Earphones"},
        {"earphones", "Earphones"},
        {"earphone", "Earphones"},
        {"headphones", "Earphones"},
        {"headset", "Earphones"},
        {"wallet", "Wallet"},
        {"purse", "Wallet"},
        {"cardholder", "Wallet"},
        {"calculator", "Calculator"},
        {"calc", "Calculator"},
        {"umbrella", "Umbrella"},
        {"keys", "Keys"},
        {"key", "Keys"},
        {"keychain", "Keys"},
        {"phone", "Phone"},
        {"iphone", "Phone"},
        {"smartphone", "Phone"},
        {"handphone", "Phone"},
        {"charger", "Charger or cable"},
        {"cable", "Charger or cable"},
        {"adapter", "Charger or cable"},
        {"powerbank", "Power bank"},
        {"glasses", "Glasses"},
        {"spectacles", "Glasses"},
        {"specs", "Glasses"},
        {"sunglasses", "Glasses"},
        {"watch", "Watch or jewellery"},
        {"jewellery", "Watch or jewellery"},
        {"jewelry", "Watch or jewellery"},
        {"ring", "Watch or jewellery"},
        {"bracelet", "Watch or jewellery"},
        {"necklace", "Watch or jewellery"},
        {"hoodie", "Clothing"},
        {"jacket", "Clothing"},
        {"sweater", "Clothing"},
        {"shirt", "Clothing"},
        {"cap", "Clothing"},
        {"bag", "Bag"},
        {"backpack", "Bag"},
        {"tote", "Bag"},
        {"pouch", "Bag"},
        {"shoes", "Shoes"},
        {"shoe", "Shoes"},
        {"sneakers", "Shoes"},
        {"matric", "Student card"},
        {"card", "Student card"},
        {"passport", "Documents"},
        {"document", "Documents"},
        {"documents", "Documents"},
        {"folder", "Documents"},
        {"book", "Books or notes"},
        {"books", "Books or notes"},
        {"notes", "Books or notes"},
        {"notebook", "Books or notes"},
        {"textbook", "Books or notes"},
        {"stationery", "Stationery"},
        {"pen", "Stationery"},
        {"pencil", "Stationery"}
    };

    /** Common campus item brands detected by the rule-based fallback extractor. */
    private static final String[] KNOWN_BRANDS = {
        "Casio", "Apple", "Samsung", "Sony", "Xiaomi", "Huawei", "Logitech",
        "Montigo", "Hydro Flask", "Tyeso", "Thermos", "Nike", "Adidas",
        "Uniqlo", "Muji", "Dell", "HP", "Lenovo", "Asus", "Anker", "Baseus"
    };

    /** Common English stop words ignored when selecting a fallback main keyword. */
    private static final String[] STOP_WORDS = {
        "i", "my", "me", "we", "our", "lost", "found", "missing", "left", "dropped",
        "forgot", "misplaced", "a", "an", "the", "in", "at", "on", "near", "around",
        "by", "from", "to", "for", "of", "with", "and", "or", "is", "was", "have",
        "has", "please", "help", "find", "looking", "search", "somewhere", "today", "yesterday"
    };

    private final AIHelper aiHelper;

    /**
     * Constructs an AIService using the default {@code "data"} directory.
     */
    public AIService() {
        this(new AIHelper());
    }

    /**
     * Constructs an AIService configured for the specified data directory.
     *
     * @param dataDir directory containing {@code config.txt} and {@code ai_log.txt}
     */
    public AIService(String dataDir) {
        this(new AIHelper(dataDir));
    }

    /**
     * Constructs an AIService backed by an existing {@link AIHelper}.
     *
     * @param aiHelper configured AI helper instance
     */
    public AIService(AIHelper aiHelper) {
        this.aiHelper = aiHelper != null ? aiHelper : new AIHelper();
    }

    /**
     * Returns the underlying {@link AIHelper} instance.
     *
     * @return {@link AIHelper}
     */
    public AIHelper getAIHelper() {
        return aiHelper;
    }

    /**
     * Decodes a Base64 image payload using {@link Base64Codec#decode(String)},
     * persists the binary file into {@code uploadDir}, and returns its relative path
     * (e.g., {@code "uploads/F1_1.jpg"}).
     *
     * @param base64Data Base64 string or {@code data:image/...;base64,...} URI
     * @param filePrefix base file name without extension (e.g., {@code "F1_1"})
     * @param uploadDir  target upload directory (defaults to {@code "uploads"} if null/blank)
     * @return relative path to the saved image file using {@code '/'} separators
     * @throws IOException if input is invalid, decoding yields empty bytes, or file writing fails
     */
    public String saveUploadedImage(String base64Data, String filePrefix, String uploadDir) throws IOException {
        if (base64Data == null || base64Data.trim().isEmpty()) {
            throw new IOException("Base64 image data must not be null or blank.");
        }
        if (filePrefix == null || filePrefix.trim().isEmpty()) {
            throw new IOException("File prefix must not be null or blank.");
        }

        String extension = detectImageExtension(base64Data);
        byte[] imageBytes;
        try {
            imageBytes = Base64Codec.decode(base64Data);
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid Base64 image data: " + e.getMessage(), e);
        }
        if (imageBytes.length == 0) {
            throw new IOException("Decoded image data is empty.");
        }

        String cleanDir = (uploadDir == null || uploadDir.trim().isEmpty()) ? "uploads" : trimTrailingSlashes(uploadDir.trim());
        String safePrefix = sanitizeFilePrefix(filePrefix.trim());
        String fileName = safePrefix + extension;

        Path dirPath = Paths.get(cleanDir);
        Files.createDirectories(dirPath);
        Path targetPath = dirPath.resolve(fileName);

        try (FileOutputStream out = new FileOutputStream(targetPath.toFile())) {
            out.write(imageBytes);
            out.flush();
        }

        return cleanDir.replace('\\', '/') + "/" + fileName;
    }

    /**
     * Uses Gemini Vision to inspect a Base64-encoded found item photo and extract
     * structured attributes for auto-filling the Found item submission form.
     *
     * @param base64Data Base64 payload or data URI of the item photo
     * @param mimeType   MIME type (optional; auto-detected from data URI or defaults to {@code "image/jpeg"})
     * @return populated {@link AIExtractionResult}
     * @throws AIServiceException if API key is missing, network fails, or Gemini cannot analyze the photo
     */
    public AIExtractionResult analyzeItemPhotoBase64(String base64Data, String mimeType) throws AIServiceException {
        String effectiveMime = resolveMimeType(base64Data, mimeType);
        String prompt = buildVisionPrompt();

        try {
            String raw = aiHelper.askVision(prompt, effectiveMime, base64Data);
            AIExtractionResult result = parseKeyValueLine(raw);
            if (!CampusCatalog.isValidSubCategory(result.getSubCategory())) {
                result.setSubCategory("Other");
            }
            result.setUsedFallback(false);
            result.setRawResponse(raw);
            aiHelper.logInteraction("VISION_ANALYZE", "SUCCESS",
                    "subCategory=" + result.getSubCategory() + ", colors=" + result.getColorCount()
                            + ", brand=" + result.getBrand());
            return result;
        } catch (AIServiceException e) {
            aiHelper.logInteraction("VISION_ANALYZE", "ERROR", e.getMessage());
            throw e;
        }
    }

    /**
     * Performs natural-language search over public Found items using Gemini text extraction,
     * automatically falling back to {@link #fallbackExtractFromText(String)} if Gemini is
     * unavailable or unconfigured. Progressively relaxes filters if strict multi-filter
     * search returns zero items.
     *
     * @param userQuery    free-text query from a student (e.g., {@code "I lost my black bottle in MM5"})
     * @param itemService  item repository service
     * @param claimService claim service used to exclude items with APPROVED claims
     * @return {@link SearchOutcome} containing extracted attributes, matched items, and explanation
     */
    public SearchOutcome naturalLanguageSearch(String userQuery, ItemService itemService, ClaimService claimService) {
        if (userQuery == null || userQuery.trim().isEmpty()) {
            Item[] allPublic = (itemService != null)
                    ? itemService.searchPublicFoundItems(null, null, null, 0, null, 0, -1, claimService)
                    : new Item[0];
            return new SearchOutcome(new AIExtractionResult(), allPublic,
                    "Empty query; showing all " + allPublic.length + " active public found item(s).");
        }

        String trimmedQuery = userQuery.trim();
        AIExtractionResult extraction;

        try {
            String prompt = buildNaturalLanguageSearchPrompt(trimmedQuery);
            String raw = aiHelper.askText(prompt);
            extraction = parseKeyValueLine(raw);
            if (!extraction.getSubCategory().isEmpty()
                    && !CampusCatalog.isValidSubCategory(extraction.getSubCategory())) {
                extraction.setSubCategory("");
            }
            if (!extraction.getLocationId().isEmpty()) {
                String resolvedLoc = CampusCatalog.resolveLocationId(extraction.getLocationId());
                extraction.setLocationId(resolvedLoc != null ? resolvedLoc : "");
            }
            extraction.setUsedFallback(false);
            extraction.setRawResponse(raw);
            aiHelper.logInteraction("NL_SEARCH", "SUCCESS",
                    "query=" + trimmedQuery + " -> subCategory=" + extraction.getSubCategory()
                            + ", location=" + extraction.getLocationId());
        } catch (AIServiceException e) {
            aiHelper.logInteraction("NL_SEARCH_FALLBACK", "FALLBACK",
                    e.getMessage() + " | query=" + trimmedQuery);
            extraction = fallbackExtractFromText(trimmedQuery);
        }

        if (itemService == null) {
            return new SearchOutcome(extraction, new Item[0],
                    buildExplanation(extraction, "no item service available", 0));
        }

        String subCat = extraction.getSubCategory().isEmpty() ? null : extraction.getSubCategory();
        String[] colors = extraction.getColors();
        int colorCount = colors.length;
        String[] locations = extraction.getLocationId().isEmpty()
                ? null
                : new String[] { extraction.getLocationId() };
        int locCount = (locations != null) ? 1 : 0;
        String brandKw = extraction.getBrand().isEmpty() ? null : extraction.getBrand();
        String mainKw = extraction.getKeyword().isEmpty() ? null : extraction.getKeyword();

        Item[] matched = new Item[0];
        String strategy = "strict filter match";

        // Tier 1: All extracted filters (including brand if present)
        if (subCat != null || colorCount > 0 || locCount > 0 || brandKw != null) {
            matched = itemService.searchPublicFoundItems(
                    brandKw, subCat, colors, colorCount, locations, locCount, -1, claimService);
        }

        // Tier 2: Drop brand keyword if strict search returned 0
        if (matched.length == 0 && brandKw != null && (subCat != null || colorCount > 0 || locCount > 0)) {
            matched = itemService.searchPublicFoundItems(
                    null, subCat, colors, colorCount, locations, locCount, -1, claimService);
            if (matched.length > 0) {
                strategy = "relaxed brand filter";
            }
        }

        // Tier 3: Category + color (relax location)
        if (matched.length == 0 && locCount > 0 && (subCat != null || colorCount > 0)) {
            matched = itemService.searchPublicFoundItems(
                    null, subCat, colors, colorCount, null, 0, -1, claimService);
            if (matched.length > 0) {
                strategy = "relaxed location filter (matched category/colour)";
            }
        }

        // Tier 4: Category only (relax colour and location)
        if (matched.length == 0 && subCat != null && (colorCount > 0 || locCount > 0)) {
            matched = itemService.searchPublicFoundItems(
                    null, subCat, null, 0, null, 0, -1, claimService);
            if (matched.length > 0) {
                strategy = "relaxed colour and location filters (matched category)";
            }
        }

        // Tier 5: Keyword-only search
        if (matched.length == 0 && mainKw != null) {
            matched = itemService.searchPublicFoundItems(
                    mainKw, null, null, 0, null, 0, -1, claimService);
            if (matched.length > 0) {
                strategy = "keyword-only search ('" + mainKw + "')";
            }
        }

        // Tier 6: Location-only search if location was extracted
        if (matched.length == 0 && locCount > 0) {
            matched = itemService.searchPublicFoundItems(
                    null, null, null, 0, locations, locCount, -1, claimService);
            if (matched.length > 0) {
                strategy = "location-only fallback";
            }
        }

        String explanation = buildExplanation(extraction, strategy, matched.length);
        return new SearchOutcome(extraction, matched, explanation);
    }

    /**
     * Pure-Java rule-based natural-language extractor used automatically when Gemini AI
     * is offline, unconfigured, or returns an error.
     *
     * @param query raw user query string
     * @return {@link AIExtractionResult} populated with {@code usedFallback = true}
     */
    public AIExtractionResult fallbackExtractFromText(String query) {
        AIExtractionResult result = new AIExtractionResult();
        result.setUsedFallback(true);
        result.setRawResponse(query == null ? "" : query);
        if (query == null || query.trim().isEmpty()) {
            return result;
        }

        String[] tokens = tokenizeLowercase(query);
        int tokenCount = tokens.length;

        // 1. Extract valid UI colors from tokens
        for (int i = 0; i < tokenCount; i++) {
            result.addColor(tokens[i]);
        }

        // 2. Extract campus location using 3-word, 2-word, then 1-word contiguous windows
        String matchedLocPhrase = "";
        for (int window = 3; window >= 1 && result.getLocationId().isEmpty(); window--) {
            for (int i = 0; i <= tokenCount - window; i++) {
                String phrase = joinTokens(tokens, i, window);
                String resolved = CampusCatalog.resolveLocationId(phrase);
                if (resolved != null) {
                    result.setLocationId(resolved);
                    matchedLocPhrase = phrase;
                    break;
                }
            }
        }

        // 3. Extract sub-category via multi-word and single-word synonym table
        String matchedItemToken = "";
        for (int s = 0; s < SUBCATEGORY_SYNONYMS.length && result.getSubCategory().isEmpty(); s++) {
            String synonym = SUBCATEGORY_SYNONYMS[s][0];
            String mappedSubCat = SUBCATEGORY_SYNONYMS[s][1];
            if (containsPhrase(tokens, tokenCount, synonym)) {
                result.setSubCategory(mappedSubCat);
                matchedItemToken = synonym;
            }
        }

        // 4. Extract known brands
        for (int b = 0; b < KNOWN_BRANDS.length && result.getBrand().isEmpty(); b++) {
            if (containsPhrase(tokens, tokenCount, KNOWN_BRANDS[b].toLowerCase())) {
                result.setBrand(KNOWN_BRANDS[b]);
            }
        }

        // 5. Choose a primary keyword
        if (!matchedItemToken.isEmpty()) {
            result.setKeyword(matchedItemToken);
        } else if (!result.getBrand().isEmpty()) {
            result.setKeyword(result.getBrand());
        } else {
            for (int i = 0; i < tokenCount; i++) {
                String tok = tokens[i];
                if (tok.length() < 2) {
                    continue;
                }
                if (isStopWord(tok)) {
                    continue;
                }
                if (AIExtractionResult.normalizeValidColor(tok) != null) {
                    continue;
                }
                if (!matchedLocPhrase.isEmpty() && matchedLocPhrase.contains(tok)) {
                    continue;
                }
                result.setKeyword(tok);
                break;
            }
        }

        return result;
    }

    private static String buildVisionPrompt() {
        StringBuilder sb = new StringBuilder();
        sb.append("You are an assistant for UM FindBack (Universiti Malaya Campus Lost & Found). ");
        sb.append("Inspect this found item photo and respond with STRICTLY ONE LINE in this exact format:\n");
        sb.append("SUBCATEGORY=<valid subCategory>; COLORS=<comma-separated valid colors>; NAME=<short item title>; BRAND=<brand or NONE>; DESCRIPTION=<distinctive marks, stickers, scratches, or features>\n");
        sb.append("Valid subCategory values: ");
        appendCatalogSubCategories(sb);
        sb.append(".\nValid color values: ");
        appendValidColors(sb);
        sb.append(".\nDo not add markdown, bullet points, or extra lines.");
        return sb.toString();
    }

    private static String buildNaturalLanguageSearchPrompt(String userQuery) {
        StringBuilder sb = new StringBuilder();
        sb.append("You are an assistant for UM FindBack (Universiti Malaya Campus Lost & Found). ");
        sb.append("Extract structured search filters from the student's lost-item query and respond with STRICTLY ONE LINE:\n");
        sb.append("SUBCATEGORY=<valid subCategory or NONE>; COLORS=<comma-separated valid colors or NONE>; LOCATION=<valid locationId or NONE>; BRAND=<brand or NONE>; KEYWORD=<main noun or NONE>\n");
        sb.append("Valid subCategory values: ");
        appendCatalogSubCategories(sb);
        sb.append(".\nValid color values: ");
        appendValidColors(sb);
        sb.append(".\nValid locationId values: ");
        String[] locIds = CampusCatalog.getAllLocationIds();
        for (int i = 0; i < locIds.length; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(locIds[i]).append(" (").append(CampusCatalog.getLocationName(locIds[i])).append(')');
        }
        sb.append(".\nCommon UM aliases: MM5=fsktm, Main Lib=main-library, KK12=kk12, KK8=kk8, DTC=dtc.\n");
        sb.append("Student query: ").append(userQuery);
        return sb.toString();
    }

    private static void appendCatalogSubCategories(StringBuilder sb) {
        String[] groups = CampusCatalog.getAllGroupNames();
        boolean first = true;
        for (int g = 0; g < groups.length; g++) {
            String[] subCats = CampusCatalog.getSubCategoriesForGroup(groups[g]);
            for (int s = 0; s < subCats.length; s++) {
                if (!first) {
                    sb.append(", ");
                }
                sb.append(subCats[s]);
                first = false;
            }
        }
    }

    private static void appendValidColors(StringBuilder sb) {
        for (int i = 0; i < AIExtractionResult.VALID_UI_COLORS.length; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(AIExtractionResult.VALID_UI_COLORS[i]);
        }
    }

    /**
     * Parses a semicolon-separated {@code KEY=VALUE} line returned by Gemini into an {@link AIExtractionResult}.
     */
    private static AIExtractionResult parseKeyValueLine(String rawText) {
        AIExtractionResult result = new AIExtractionResult();
        if (rawText == null || rawText.trim().isEmpty()) {
            return result;
        }
        // Collapse accidental multi-line formatting into a single line
        String singleLine = rawText.replace('\r', ' ').replace('\n', ';').trim();
        String[] segments = FileManager.splitByDelimiter(singleLine, ';');

        for (int i = 0; i < segments.length; i++) {
            String seg = segments[i].trim();
            int eqIdx = seg.indexOf('=');
            if (eqIdx <= 0) {
                continue;
            }
            String key = seg.substring(0, eqIdx).trim().toUpperCase();
            String val = seg.substring(eqIdx + 1).trim();
            if (val.isEmpty() || "NONE".equalsIgnoreCase(val) || "N/A".equalsIgnoreCase(val) || "UNKNOWN".equalsIgnoreCase(val)) {
                continue;
            }

            if ("SUBCATEGORY".equals(key)) {
                result.setSubCategory(val);
            } else if ("COLORS".equals(key) || "COLOR".equals(key)) {
                String[] colorParts = FileManager.splitByDelimiter(val, ',');
                for (int c = 0; c < colorParts.length; c++) {
                    result.addColor(colorParts[c]);
                }
            } else if ("LOCATION".equals(key)) {
                result.setLocationId(val);
            } else if ("NAME".equals(key)) {
                result.setName(val);
            } else if ("BRAND".equals(key)) {
                result.setBrand(val);
            } else if ("DESCRIPTION".equals(key)) {
                result.setDescription(val);
            } else if ("KEYWORD".equals(key)) {
                result.setKeyword(val);
            }
        }
        return result;
    }

    private static String buildExplanation(AIExtractionResult ex, String strategy, int matchCount) {
        StringBuilder sb = new StringBuilder();
        sb.append(ex.isUsedFallback() ? "Rule-based fallback extracted " : "Gemini AI extracted ");
        boolean anyField = false;
        if (!ex.getSubCategory().isEmpty()) {
            sb.append("category='").append(ex.getSubCategory()).append('\'');
            anyField = true;
        }
        if (ex.getColorCount() > 0) {
            if (anyField) {
                sb.append(", ");
            }
            sb.append("colours=[");
            String[] colors = ex.getColors();
            for (int i = 0; i < colors.length; i++) {
                if (i > 0) {
                    sb.append(", ");
                }
                sb.append(colors[i]);
            }
            sb.append(']');
            anyField = true;
        }
        if (!ex.getLocationId().isEmpty()) {
            if (anyField) {
                sb.append(", ");
            }
            sb.append("location='").append(CampusCatalog.getLocationName(ex.getLocationId()))
                    .append("' (").append(ex.getLocationId()).append(')');
            anyField = true;
        }
        if (!ex.getBrand().isEmpty()) {
            if (anyField) {
                sb.append(", ");
            }
            sb.append("brand='").append(ex.getBrand()).append('\'');
            anyField = true;
        }
        if (!anyField && !ex.getKeyword().isEmpty()) {
            sb.append("keyword='").append(ex.getKeyword()).append('\'');
            anyField = true;
        }
        if (!anyField) {
            sb.append("no specific filters");
        }
        sb.append("; found ").append(matchCount).append(" item(s) via ").append(strategy).append('.');
        return sb.toString();
    }

    private static String[] tokenizeLowercase(String text) {
        String[] buffer = new String[MAX_QUERY_TOKENS];
        int count = 0;
        StringBuilder current = new StringBuilder();

        for (int i = 0; i < text.length(); i++) {
            char ch = Character.toLowerCase(text.charAt(i));
            if ((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9') || ch == '-' || ch == 'é') {
                current.append(ch);
            } else if (current.length() > 0) {
                if (count < MAX_QUERY_TOKENS) {
                    buffer[count++] = current.toString();
                }
                current.setLength(0);
            }
        }
        if (current.length() > 0 && count < MAX_QUERY_TOKENS) {
            buffer[count++] = current.toString();
        }

        String[] result = new String[count];
        for (int i = 0; i < count; i++) {
            result[i] = buffer[i];
        }
        return result;
    }

    private static String joinTokens(String[] tokens, int start, int length) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < length; i++) {
            if (i > 0) {
                sb.append(' ');
            }
            sb.append(tokens[start + i]);
        }
        return sb.toString();
    }

    private static boolean containsPhrase(String[] tokens, int tokenCount, String phrase) {
        String[] phraseTokens = tokenizeLowercase(phrase);
        int pLen = phraseTokens.length;
        if (pLen == 0 || pLen > tokenCount) {
            return false;
        }
        for (int i = 0; i <= tokenCount - pLen; i++) {
            boolean allMatch = true;
            for (int j = 0; j < pLen; j++) {
                if (!tokens[i + j].equals(phraseTokens[j])) {
                    allMatch = false;
                    break;
                }
            }
            if (allMatch) {
                return true;
            }
        }
        return false;
    }

    private static boolean isStopWord(String word) {
        for (int i = 0; i < STOP_WORDS.length; i++) {
            if (STOP_WORDS[i].equals(word)) {
                return true;
            }
        }
        return false;
    }

    private static String detectImageExtension(String base64Data) {
        String lower = base64Data.trim().toLowerCase();
        if (lower.startsWith("data:image/png")) {
            return ".png";
        }
        if (lower.startsWith("data:image/webp")) {
            return ".webp";
        }
        if (lower.startsWith("data:image/gif")) {
            return ".gif";
        }
        return ".jpg";
    }

    private static String resolveMimeType(String base64Data, String explicitMime) {
        if (explicitMime != null && !explicitMime.trim().isEmpty()) {
            return explicitMime.trim();
        }
        if (base64Data != null) {
            String lower = base64Data.trim().toLowerCase();
            if (lower.startsWith("data:")) {
                int semi = lower.indexOf(';');
                if (semi > 5) {
                    return lower.substring(5, semi);
                }
            }
        }
        return "image/jpeg";
    }

    private static String sanitizeFilePrefix(String prefix) {
        StringBuilder sb = new StringBuilder(prefix.length());
        for (int i = 0; i < prefix.length(); i++) {
            char ch = prefix.charAt(i);
            if ((ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z')
                    || (ch >= '0' && ch <= '9') || ch == '_' || ch == '-') {
                sb.append(ch);
            } else {
                sb.append('_');
            }
        }
        return sb.length() > 0 ? sb.toString() : "upload";
    }

    private static String trimTrailingSlashes(String path) {
        int end = path.length();
        while (end > 1 && (path.charAt(end - 1) == '/' || path.charAt(end - 1) == '\\')) {
            end--;
        }
        return path.substring(0, end);
    }
}
