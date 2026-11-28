package com.um.findback.ai;

import com.um.findback.exception.AIServiceException;
import com.um.findback.model.User;
import com.um.findback.persistence.FileManager;
import com.um.findback.util.Base64Codec;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;

/**
 * Low-level Gemini REST HTTP client, configuration loader, manual JSON serializer/scanner,
 * and UTF-8 AI audit logger. Built strictly with standard JDK networking and I/O classes.
 */
public class AIHelper {

    /** Default Gemini model used when {@code MODEL} is omitted in {@code config.txt}. */
    public static final String DEFAULT_MODEL = "gemini-2.5-flash";

    /** Template placeholder API key written when auto-creating {@code config.txt}. */
    public static final String PLACEHOLDER_API_KEY = "YOUR_GEMINI_API_KEY_HERE";

    /** HTTP connection timeout in milliseconds. */
    public static final int CONNECT_TIMEOUT_MS = 8000;

    /** HTTP read timeout in milliseconds. */
    public static final int READ_TIMEOUT_MS = 15000;

    private static final String CONFIG_FILE = "config.txt";
    private static final String LOG_FILE = "ai_log.txt";
    private static final String GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models/";

    private final Path dataDirPath;

    /**
     * Constructs an AIHelper using the default {@code "data"} directory.
     */
    public AIHelper() {
        this(FileManager.DEFAULT_DATA_DIR);
    }

    /**
     * Constructs an AIHelper storing {@code config.txt} and {@code ai_log.txt}
     * inside the specified directory.
     *
     * @param dataDir path to the data directory (defaults to {@code "data"} if null/blank)
     */
    public AIHelper(String dataDir) {
        String effectiveDir = (dataDir == null || dataDir.trim().isEmpty())
                ? FileManager.DEFAULT_DATA_DIR
                : dataDir.trim();
        this.dataDirPath = Paths.get(effectiveDir);
    }

    /**
     * Returns the data directory managed by this helper.
     *
     * @return {@link Path} to the data directory
     */
    public Path getDataDirPath() {
        return dataDirPath;
    }

    /**
     * Sends a text-only prompt to Gemini's {@code generateContent} REST endpoint
     * and returns the extracted model response text.
     *
     * @param prompt natural-language prompt
     * @return generated text response from Gemini
     * @throws AIServiceException if API key is missing, network/HTTP fails, or response cannot be parsed
     */
    public String askText(String prompt) throws AIServiceException {
        if (prompt == null || prompt.trim().isEmpty()) {
            throw new AIServiceException("Prompt must not be null or blank.");
        }
        String[] config = loadConfig();
        String apiKey = config[0];
        String model = config[1];

        StringBuilder jsonBody = new StringBuilder(prompt.length() + 64);
        jsonBody.append("{\"contents\":[{\"parts\":[{\"text\":\"");
        jsonBody.append(escapeJson(prompt));
        jsonBody.append("\"}]}]}");

        return postToGemini(model, apiKey, jsonBody.toString());
    }

    /**
     * Sends a multimodal prompt with an inline Base64-encoded image to Gemini's
     * {@code generateContent} REST endpoint and returns the extracted model response text.
     * Automatically strips any {@code data:...;base64,} prefix before embedding JSON.
     *
     * @param prompt      instructional prompt describing what to extract from the image
     * @param mimeType    image MIME type (defaults to {@code "image/jpeg"} if null/blank)
     * @param base64Image Base64 image payload or data URI
     * @return generated text response from Gemini
     * @throws AIServiceException if API key is missing, image payload is blank, network fails, or response is invalid
     */
    public String askVision(String prompt, String mimeType, String base64Image) throws AIServiceException {
        if (prompt == null || prompt.trim().isEmpty()) {
            throw new AIServiceException("Vision prompt must not be null or blank.");
        }
        String cleanBase64 = removeWhitespace(Base64Codec.stripDataUriPrefix(base64Image));
        if (cleanBase64.isEmpty()) {
            throw new AIServiceException("Base64 image payload must not be null or blank.");
        }
        String effectiveMime = (mimeType == null || mimeType.trim().isEmpty()) ? "image/jpeg" : mimeType.trim();

        String[] config = loadConfig();
        String apiKey = config[0];
        String model = config[1];

        StringBuilder jsonBody = new StringBuilder(prompt.length() + cleanBase64.length() + 128);
        jsonBody.append("{\"contents\":[{\"parts\":[{\"text\":\"");
        jsonBody.append(escapeJson(prompt));
        jsonBody.append("\"},{\"inline_data\":{\"mime_type\":\"");
        jsonBody.append(escapeJson(effectiveMime));
        jsonBody.append("\",\"data\":\"");
        jsonBody.append(escapeJson(cleanBase64));
        jsonBody.append("\"}}]}]}");

        return postToGemini(model, apiKey, jsonBody.toString());
    }

    /**
     * Appends an audit entry to {@code <dataDir>/ai_log.txt} in UTF-8 using the format
     * {@code timestamp|operation|status|sanitizedDetail}.
     *
     * @param operation short operation identifier (e.g., {@code "VISION_ANALYZE"}, {@code "NL_SEARCH_FALLBACK"})
     * @param status    outcome label (e.g., {@code "SUCCESS"}, {@code "ERROR"}, {@code "FALLBACK"})
     * @param detail    additional details (automatically sanitized for single-line pipe safety)
     */
    public void logInteraction(String operation, String status, String detail) {
        try {
            Files.createDirectories(dataDirPath);
            Path logPath = dataDirPath.resolve(LOG_FILE);
            String timestamp = LocalDateTime.now().toString();
            String line = timestamp + "|"
                    + User.sanitize(operation) + "|"
                    + User.sanitize(status) + "|"
                    + User.sanitize(detail);

            try (BufferedWriter writer = new BufferedWriter(
                    new OutputStreamWriter(new FileOutputStream(logPath.toFile(), true), StandardCharsets.UTF_8))) {
                writer.write(line);
                writer.newLine();
                writer.flush();
            }
        } catch (IOException e) {
            System.err.println("[AIHelper WARNING] Failed to write AI audit log: " + e.getMessage());
        }
    }

    /**
     * Reads {@code API_KEY} and optional {@code MODEL} from {@code <dataDir>/config.txt}.
     * Creates a template file if {@code config.txt} does not exist yet.
     *
     * @return 2-element plain array {@code {apiKey, model}}
     * @throws AIServiceException if {@code config.txt} had to be created or {@code API_KEY} is unconfigured
     */
    private String[] loadConfig() throws AIServiceException {
        Path configPath = dataDirPath.resolve(CONFIG_FILE);
        try {
            Files.createDirectories(dataDirPath);
            if (!Files.exists(configPath)) {
                try (BufferedWriter writer = new BufferedWriter(
                        new OutputStreamWriter(new FileOutputStream(configPath.toFile()), StandardCharsets.UTF_8))) {
                    writer.write("API_KEY=" + PLACEHOLDER_API_KEY);
                    writer.newLine();
                    writer.write("MODEL=" + DEFAULT_MODEL);
                    writer.newLine();
                    writer.flush();
                }
                throw new AIServiceException("API key not configured in config.txt");
            }

            String apiKey = "";
            String model = DEFAULT_MODEL;

            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(new FileInputStream(configPath.toFile()), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String trimmed = line.trim();
                    if (trimmed.isEmpty() || trimmed.charAt(0) == '#') {
                        continue;
                    }
                    int eqIndex = trimmed.indexOf('=');
                    if (eqIndex <= 0) {
                        continue;
                    }
                    String key = trimmed.substring(0, eqIndex).trim();
                    String val = trimmed.substring(eqIndex + 1).trim();
                    if ("API_KEY".equalsIgnoreCase(key)) {
                        apiKey = val;
                    } else if ("MODEL".equalsIgnoreCase(key) && !val.isEmpty()) {
                        model = val;
                    }
                }
            }

            String envKey = System.getenv("GEMINI_API_KEY");
            String envModel = System.getenv("GEMINI_MODEL");
            if (envKey != null && !envKey.trim().isEmpty() && !PLACEHOLDER_API_KEY.equals(envKey.trim())) {
                String resolvedModel = (envModel != null && !envModel.trim().isEmpty()) ? envModel.trim() : model;
                return new String[] { envKey.trim(), resolvedModel };
            }

            if (apiKey.isEmpty() || PLACEHOLDER_API_KEY.equals(apiKey)) {
                throw new AIServiceException("API key not configured in config.txt or GEMINI_API_KEY");
            }
            return new String[] { apiKey, model };
        } catch (IOException e) {
            throw new AIServiceException("Failed to read or initialize " + configPath + ": " + e.getMessage(), e);
        }
    }

    private String postToGemini(String model, String apiKey, String jsonPayload) throws AIServiceException {
        HttpURLConnection conn = null;
        try {
            String endpoint = GEMINI_BASE_URL + model + ":generateContent?key=" + apiKey;
            URL url = URI.create(endpoint).toURL();
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setRequestProperty("Accept", "application/json");

            byte[] payloadBytes = jsonPayload.getBytes(StandardCharsets.UTF_8);
            try (OutputStream out = conn.getOutputStream()) {
                out.write(payloadBytes);
                out.flush();
            }

            int statusCode = conn.getResponseCode();
            InputStream stream = (statusCode >= 400) ? conn.getErrorStream() : conn.getInputStream();
            String responseBody = readStreamToString(stream);

            if (statusCode >= 400) {
                String snippet = responseBody.length() > 300 ? responseBody.substring(0, 300) + "..." : responseBody;
                throw new AIServiceException("Gemini API returned HTTP " + statusCode + ": " + snippet);
            }

            String extractedText = extractGeminiText(responseBody);
            if (extractedText == null || extractedText.trim().isEmpty()) {
                throw new AIServiceException("Gemini API returned an empty or unparseable response.");
            }
            return extractedText.trim();
        } catch (AIServiceException e) {
            throw e;
        } catch (IOException | IllegalArgumentException e) {
            throw new AIServiceException("Network or HTTP error calling Gemini API: " + e.getMessage(), e);
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static String readStreamToString(InputStream stream) throws IOException {
        if (stream == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            char[] buffer = new char[1024];
            int read;
            while ((read = reader.read(buffer)) != -1) {
                sb.append(buffer, 0, read);
            }
        }
        return sb.toString();
    }

    /**
     * Escapes a Java string for safe embedding inside a JSON double-quoted string literal.
     *
     * @param input raw string
     * @return JSON-escaped string (without outer quotes)
     */
    public static String escapeJson(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(input.length() + 16);
        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);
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
     * Extracts the generated {@code "text"} string value from a Gemini JSON response
     * using a manual character-by-character JSON string scanner that properly handles
     * {@code \"}, {@code \\}, {@code \n}, and Unicode {@code \\uXXXX} escape sequences.
     *
     * @param json raw JSON response body from Gemini
     * @return unescaped generated text, or {@code null} if not found
     * @throws AIServiceException if an invalid JSON escape sequence is encountered
     */
    public static String extractGeminiText(String json) throws AIServiceException {
        if (json == null || json.isEmpty()) {
            return null;
        }
        int len = json.length();
        int searchStart = 0;

        // Narrow scan into "candidates" if present so metadata fields are never confused with content
        int candPos = findJsonKeyValueStart(json, 0, "candidates");
        if (candPos != -1) {
            searchStart = candPos;
        }

        int valueStart = findJsonKeyValueStart(json, searchStart, "text");
        if (valueStart == -1 || valueStart >= len || json.charAt(valueStart) != '"') {
            return null;
        }

        StringBuilder out = new StringBuilder();
        int i = valueStart + 1;
        while (i < len) {
            char ch = json.charAt(i++);
            if (ch == '"') {
                return out.toString();
            }
            if (ch == '\\') {
                if (i >= len) {
                    throw new AIServiceException("Truncated escape sequence in Gemini JSON response.");
                }
                char esc = json.charAt(i++);
                switch (esc) {
                    case '"':
                        out.append('"');
                        break;
                    case '\\':
                        out.append('\\');
                        break;
                    case '/':
                        out.append('/');
                        break;
                    case 'b':
                        out.append('\b');
                        break;
                    case 'f':
                        out.append('\f');
                        break;
                    case 'n':
                        out.append('\n');
                        break;
                    case 'r':
                        out.append('\r');
                        break;
                    case 't':
                        out.append('\t');
                        break;
                    case 'u':
                        if (i + 4 > len) {
                            throw new AIServiceException("Incomplete \\uXXXX escape in Gemini JSON response.");
                        }
                        String hex = json.substring(i, i + 4);
                        try {
                            out.append((char) Integer.parseInt(hex, 16));
                        } catch (NumberFormatException e) {
                            throw new AIServiceException("Invalid \\uXXXX escape in Gemini JSON response: " + hex, e);
                        }
                        i += 4;
                        break;
                    default:
                        out.append(esc);
                        break;
                }
            } else {
                out.append(ch);
            }
        }
        throw new AIServiceException("Unterminated JSON string in Gemini response.");
    }

    /**
     * Scans JSON text from {@code fromIndex} to locate a property key equal to {@code targetKey}
     * followed by {@code ':'}, returning the index of the first non-whitespace character of its value.
     */
    private static int findJsonKeyValueStart(String json, int fromIndex, String targetKey) {
        int len = json.length();
        int i = fromIndex;
        while (i < len) {
            char ch = json.charAt(i);
            if (ch == '"') {
                StringBuilder keyBuf = new StringBuilder();
                i++;
                while (i < len) {
                    char c = json.charAt(i++);
                    if (c == '\\' && i < len) {
                        keyBuf.append(json.charAt(i++));
                    } else if (c == '"') {
                        break;
                    } else {
                        keyBuf.append(c);
                    }
                }
                int afterQuote = skipWhitespace(json, i);
                if (afterQuote < len && json.charAt(afterQuote) == ':') {
                    int valStart = skipWhitespace(json, afterQuote + 1);
                    if (targetKey.equals(keyBuf.toString())) {
                        return valStart;
                    }
                    i = valStart;
                } else {
                    i = afterQuote;
                }
            } else {
                i++;
            }
        }
        return -1;
    }

    private static int skipWhitespace(String s, int index) {
        int len = s.length();
        int i = index;
        while (i < len) {
            char ch = s.charAt(i);
            if (ch == ' ' || ch == '\t' || ch == '\r' || ch == '\n') {
                i++;
            } else {
                break;
            }
        }
        return i;
    }

    private static String removeWhitespace(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch != ' ' && ch != '\t' && ch != '\r' && ch != '\n') {
                sb.append(ch);
            }
        }
        return sb.toString();
    }
}
