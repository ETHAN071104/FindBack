package com.um.findback;

import com.um.findback.ai.AIExtractionResult;
import com.um.findback.ai.SearchOutcome;
import com.um.findback.exception.AIServiceException;
import com.um.findback.exception.InvalidInputException;
import com.um.findback.exception.StorageFullException;
import com.um.findback.model.Item;
import com.um.findback.service.AIService;
import com.um.findback.service.ClaimService;
import com.um.findback.service.ItemService;
import com.um.findback.util.Base64Codec;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;

/**
 * Standalone Phase 4 verification harness for UM FindBack.
 * Verifies pure-Java {@link Base64Codec}, uploaded image persistence,
 * natural-language search with automatic rule-based fallback and audit logging,
 * and clean {@link AIServiceException} handling for Vision requests without an API key.
 */
public class Phase4Test {

    private static final String TEST_DATA_DIR = "data_test";
    private static final String TEST_UPLOAD_DIR = "uploads_test";

    /**
     * Entry point executing all Phase 4 AI and image persistence checks.
     *
     * @param args command-line arguments (unused)
     */
    public static void main(String[] args) {
        System.out.println("=================================================================");
        System.out.println("  UM FindBack - Phase 4 AI, Vision & Base64 Verification");
        System.out.println("=================================================================\n");

        try {
            cleanPhase4Artifacts();

            AIService aiService = new AIService(TEST_DATA_DIR);
            ItemService itemService = new ItemService();
            ClaimService claimService = new ClaimService();

            // -----------------------------------------------------------------
            // 1. Base64Codec Round-Trip & Image Upload Storage Test
            // -----------------------------------------------------------------
            System.out.println("--- 1. Base64Codec & Image Upload Persistence ---");
            byte[] sampleJpegBytes = new byte[] {
                (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0,
                0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00, 0x01,
                0x55, 0x4D, 0x2D, 0x46, 0x69, 0x6E, 0x64, 0x42, 0x61, 0x63, 0x6B,
                (byte) 0xFF, (byte) 0xD9
            };
            String encoded = Base64Codec.encode(sampleJpegBytes);
            String dataUri = "data:image/jpeg;base64," + encoded;

            byte[] decoded = Base64Codec.decode(dataUri);
            assertTrue(decoded.length == sampleJpegBytes.length, "Decoded Base64 byte length mismatch.");
            for (int i = 0; i < sampleJpegBytes.length; i++) {
                assertTrue(decoded[i] == sampleJpegBytes[i], "Decoded byte mismatch at index " + i);
            }
            System.out.println("[PASS] Base64Codec round-trip exact match (" + sampleJpegBytes.length + " bytes -> '" + encoded + "').");

            String savedRelativePath = aiService.saveUploadedImage(dataUri, "F1_1", TEST_UPLOAD_DIR);
            Path savedPath = Paths.get(savedRelativePath);
            assertTrue(Files.exists(savedPath), "Saved image file does not exist: " + savedRelativePath);
            assertTrue(Files.size(savedPath) == sampleJpegBytes.length, "Saved file size mismatch.");
            System.out.println("[PASS] Saved uploaded image to '" + savedRelativePath
                    + "' (" + Files.size(savedPath) + " bytes).\n");

            // -----------------------------------------------------------------
            // 2. Natural Language Search + Automatic Rule-Based Fallback Test
            // -----------------------------------------------------------------
            System.out.println("--- 2. Natural Language Search & Rule-Based Fallback ---");
            String today = LocalDate.now().toString();

            Item fsktmBottle = new Item(
                    itemService.generateNextId(Item.TYPE_FOUND),
                    Item.TYPE_FOUND,
                    "B",
                    "Water bottle",
                    today,
                    today
            );
            fsktmBottle.setName("Insulated bottle");
            fsktmBottle.setBrand("Montigo");
            fsktmBottle.addColor("Black");
            fsktmBottle.addLocation("fsktm");
            itemService.addItem(fsktmBottle);

            Item dtcCalc = new Item(
                    itemService.generateNextId(Item.TYPE_FOUND),
                    Item.TYPE_FOUND,
                    "P",
                    "Calculator",
                    today,
                    today
            );
            dtcCalc.setBrand("Casio");
            dtcCalc.addColor("Silver");
            dtcCalc.addLocation("dtc");
            itemService.addItem(dtcCalc);

            String query = "I lost my black bottle in MM5";
            SearchOutcome outcome = aiService.naturalLanguageSearch(query, itemService, claimService);
            AIExtractionResult extracted = outcome.getExtraction();

            assertTrue(extracted.isUsedFallback(), "Expected rule-based fallback to trigger without API key.");
            assertTrue("Water bottle".equals(extracted.getSubCategory()),
                    "Expected subCategory='Water bottle', got '" + extracted.getSubCategory() + "'.");
            assertTrue(extracted.getColorCount() == 1 && "Black".equals(extracted.getColors()[0]),
                    "Expected color='Black'.");
            assertTrue("fsktm".equals(extracted.getLocationId()),
                    "Expected locationId='fsktm', got '" + extracted.getLocationId() + "'.");
            assertTrue(outcome.getMatchCount() == 1 && fsktmBottle.getId().equals(outcome.getMatchedItems()[0].getId()),
                    "Expected exact match for black bottle at FSKTM.");

            System.out.println("[PASS] Query: \"" + query + "\"");
            System.out.println("[PASS] Fallback Extraction: " + extracted);
            System.out.println("[PASS] Explanation: " + outcome.getExplanation());
            System.out.println("[PASS] Matched Item: " + outcome.getMatchedItems()[0].getId()
                    + " -> " + outcome.getMatchedItems()[0].getDisplayTitle());

            Path configPath = Paths.get(TEST_DATA_DIR, "config.txt");
            assertTrue(Files.exists(configPath), "Template config.txt should have been auto-created.");
            System.out.println("[PASS] Auto-created template '" + configPath + "'.\n");

            // -----------------------------------------------------------------
            // 3. Vision Exception Handling & AI Audit Log Test
            // -----------------------------------------------------------------
            System.out.println("--- 3. Vision Exception Handling & Audit Log Verification ---");
            boolean visionCaught = false;
            try {
                aiService.analyzeItemPhotoBase64(dataUri, "image/jpeg");
            } catch (AIServiceException e) {
                visionCaught = true;
                System.out.println("[PASS] Caught expected AIServiceException: " + e.getMessage());
            }
            assertTrue(visionCaught, "Expected AIServiceException when API key is not configured.");

            Path logPath = Paths.get(TEST_DATA_DIR, "ai_log.txt");
            assertTrue(Files.exists(logPath), "ai_log.txt was not created.");
            String logContents = readAllText(logPath);
            assertTrue(logContents.contains("NL_SEARCH_FALLBACK"), "Missing NL_SEARCH_FALLBACK entry in ai_log.txt.");
            assertTrue(logContents.contains("VISION_ANALYZE|ERROR"), "Missing VISION_ANALYZE|ERROR entry in ai_log.txt.");
            System.out.println("[PASS] Verified '" + logPath + "' audit log entries:");
            System.out.println(logContents.trim());

            System.out.println("\n=================================================================");
            System.out.println("  ALL PHASE 4 CHECKS COMPLETED SUCCESSFULLY");
            System.out.println("=================================================================");
        } catch (IOException | InvalidInputException | StorageFullException e) {
            System.err.println("Phase 4 test failed: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private static void cleanPhase4Artifacts() throws IOException {
        Path dataDir = Paths.get(TEST_DATA_DIR);
        if (Files.exists(dataDir)) {
            Files.deleteIfExists(dataDir.resolve("config.txt"));
            Files.deleteIfExists(dataDir.resolve("ai_log.txt"));
        }
        Path uploadDir = Paths.get(TEST_UPLOAD_DIR);
        if (Files.exists(uploadDir)) {
            Files.deleteIfExists(uploadDir.resolve("F1_1.jpg"));
        }
    }

    private static String readAllText(Path filePath) throws IOException {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(filePath.toFile()), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString();
    }

    private static void assertTrue(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException("Assertion failed: " + message);
        }
    }
}
