package com.um.findback;

import com.um.findback.exception.InvalidClaimException;
import com.um.findback.exception.InvalidInputException;
import com.um.findback.exception.ItemNotFoundException;
import com.um.findback.exception.StorageFullException;
import com.um.findback.model.Claim;
import com.um.findback.model.Item;
import com.um.findback.model.User;
import com.um.findback.persistence.FileManager;
import com.um.findback.service.ClaimService;
import com.um.findback.service.ItemService;
import com.um.findback.service.ReportGenerator;
import com.um.findback.service.UserService;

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
 * End-to-end Phase 3 verification harness for UM FindBack.
 * Verifies UTF-8 pipe-delimited persistence, atomic saving, cold restart recovery,
 * special-character round-trip escaping, sequence counter synchronization, and
 * administrative recovery report generation in an isolated {@code data_test} directory.
 */
public class Phase3Test {

    private static final String TEST_DATA_DIR = "data_test";

    /**
     * Entry point executing all Phase 3 persistence and report verification scenarios.
     *
     * @param args command-line arguments (unused)
     */
    public static void main(String[] args) {
        System.out.println("=================================================================");
        System.out.println("  UM FindBack - Phase 3 Persistence & Report Verification");
        System.out.println("=================================================================\n");

        try {
            cleanTestDirectory(TEST_DATA_DIR);

            String today = LocalDate.now().toString();
            String yesterday = LocalDate.now().minusDays(1).toString();
            String tomorrow = LocalDate.now().plusDays(1).toString();

            // -----------------------------------------------------------------
            // 1. Pre-Restart State Setup & Atomic Save
            // -----------------------------------------------------------------
            System.out.println("--- 1. Building Pre-Restart State & Saving to '" + TEST_DATA_DIR + "' ---");
            UserService userService = new UserService();
            ItemService itemService = new ItemService();
            ClaimService claimService = new ClaimService();
            FileManager fileManager = new FileManager(TEST_DATA_DIR);

            userService.seedDefaultUsers();
            User admin = userService.findById("admin");

            // LOST item L1 with multiple colors, multiple locations, and hidden match IDs
            Item lostItem = new Item(
                    itemService.generateNextId(Item.TYPE_LOST),
                    Item.TYPE_LOST,
                    "A",
                    "Calculator",
                    yesterday,
                    today
            );
            lostItem.setName("Scientific calculator");
            lostItem.setBrand("Casio");
            lostItem.setDescription("Initials A.R. scratched inside cover");
            lostItem.addColor("Black");
            lostItem.addColor("Silver");
            lostItem.addLocation("main-library");
            lostItem.addLocation("fsktm");
            lostItem.addTime("Morning");
            lostItem.addTime("Afternoon");
            lostItem.hideMatchId("F9");
            lostItem.hideMatchId("F10");
            itemService.addItem(lostItem);

            // FOUND item F1 containing pipe '|' and newline '\n' inside description
            String trickyDescription = "ClassWiz fx-570EX | blue star sticker on back\nBattery cover slightly loose | tested working";
            Item foundItem = new Item(
                    itemService.generateNextId(Item.TYPE_FOUND),
                    Item.TYPE_FOUND,
                    "B",
                    "Calculator",
                    today,
                    today
            );
            foundItem.setName("Scientific calculator");
            foundItem.setBrand("Casio");
            foundItem.setDescription(trickyDescription);
            foundItem.addColor("Black");
            foundItem.addLocation("library-entrance");
            foundItem.addTime("Afternoon");
            foundItem.addPhotoPath("uploads/f1_front.jpg");
            foundItem.addAiSuggestedField("subCategory");
            foundItem.addAiSuggestedField("colors");
            foundItem.addAiSuggestedField("brand");
            itemService.addItem(foundItem);

            // APPROVED claim C1 with 6-digit handover code and confirmed meeting proposal
            Claim approvedClaim = new Claim(
                    claimService.generateNextId(),
                    foundItem.getId(),
                    lostItem.getId(),
                    "A",
                    false,
                    "Casio fx-570EX | blue star sticker\nInitials A.R. inside slide cover",
                    "uploads/c1_proof.jpg"
            );
            approvedClaim.addMark("Sticker");
            approvedClaim.addMark("Name or initials");
            claimService.submitClaim(approvedClaim, itemService);
            claimService.approveClaim(approvedClaim.getId(), admin);
            claimService.proposeMeeting(approvedClaim.getId(), "A", itemService, "library-entrance", tomorrow, "14:30");
            claimService.acceptProposal(approvedClaim.getId(), "B", itemService);

            // COMPLETED claim C2 with thank-you message (seeded directly to keep IDs at L1, F1, C1, C2)
            Claim completedClaim = new Claim(
                    claimService.generateNextId(),
                    foundItem.getId(),
                    "",
                    "D",
                    true,
                    "Verified ownership record for historical completed handover test.",
                    ""
            );
            String completedCode = Claim.generateHandoverCode();
            completedClaim.approve(completedCode);
            completedClaim.proposeMeeting("dtc", tomorrow, "10:00", "D");
            completedClaim.confirmMeeting("B");
            completedClaim.completeHandover(completedCode, "dtc");
            completedClaim.setThanksMessage("Thank you so much | really appreciate it!\nSee you around campus.");
            claimService.addClaim(completedClaim);

            fileManager.saveAll(userService, itemService, claimService);
            System.out.println("[PASS] Saved users=" + userService.getUserCount()
                    + ", items=" + itemService.getItemCount()
                    + ", claims=" + claimService.getClaimCount() + ".\n");

            // -----------------------------------------------------------------
            // 2. Simulated Cold JVM Restart & Full Recovery Verification
            // -----------------------------------------------------------------
            System.out.println("--- 2. Simulating Cold Restart & Verifying Full Restoration ---");
            UserService reloadedUsers = new UserService();
            ItemService reloadedItems = new ItemService();
            ClaimService reloadedClaims = new ClaimService();

            FileManager restartLoader = new FileManager(TEST_DATA_DIR);
            restartLoader.loadAll(reloadedUsers, reloadedItems, reloadedClaims);

            assertTrue(reloadedUsers.getUserCount() == userService.getUserCount(),
                    "User count mismatch after reload.");
            assertTrue(reloadedUsers.findById("admin").canModerateClaims(),
                    "Admin permissions lost after reload.");
            assertTrue("STUDENT".equals(reloadedUsers.findById("A").getRole()),
                    "Student role mismatch after reload.");
            System.out.println("[PASS] Restored " + reloadedUsers.getUserCount() + " users (Student & Admin roles intact).");

            Item reloadedLost = reloadedItems.findById("L1");
            assertTrue(reloadedLost.getColorCount() == 2, "L1 colorCount mismatch.");
            assertTrue(reloadedLost.getLocationCount() == 2, "L1 locationCount mismatch.");
            assertTrue(reloadedLost.getHiddenMatchCount() == 2 && reloadedLost.isMatchHidden("F9") && reloadedLost.isMatchHidden("F10"),
                    "L1 hiddenMatchIds mismatch.");
            System.out.println("[PASS] Restored L1 with colors=" + reloadedLost.getColorCount()
                    + ", locations=" + reloadedLost.getLocationCount()
                    + ", hiddenMatches=" + reloadedLost.getHiddenMatchCount() + ".");

            Item reloadedFound = reloadedItems.findById("F1");
            assertTrue(trickyDescription.equals(reloadedFound.getDescription()),
                    "F1 escaped description did not round-trip identically.");
            assertTrue(reloadedFound.getPhotoCount() == 1 && reloadedFound.getAiSuggestedFieldCount() == 3,
                    "F1 photoPaths or aiSuggestedFields mismatch.");
            System.out.println("[PASS] Restored F1 with exact unescaped pipe '|' and newline '\\n' in description.");

            Claim reloadedC1 = reloadedClaims.findById("C1");
            assertTrue(Claim.STATUS_APPROVED.equals(reloadedC1.getStatus()), "C1 status mismatch.");
            assertTrue(approvedClaim.getHandoverCode().equals(reloadedC1.getHandoverCode()), "C1 handoverCode mismatch.");
            assertTrue(reloadedC1.isProposalConfirmed()
                    && "library-entrance".equals(reloadedC1.getProposalLocation())
                    && tomorrow.equals(reloadedC1.getProposalDate())
                    && "14:30".equals(reloadedC1.getProposalTime()),
                    "C1 meeting proposal mismatch.");
            assertTrue(approvedClaim.getApprovedAt() == reloadedC1.getApprovedAt(), "C1 approvedAt timestamp mismatch.");
            assertTrue(approvedClaim.getEvidenceText().equals(reloadedC1.getEvidenceText()), "C1 evidenceText mismatch.");
            System.out.println("[PASS] Restored C1 (APPROVED, handoverCode=" + reloadedC1.getHandoverCode()
                    + ", proposalConfirmed=" + reloadedC1.isProposalConfirmed() + ").");

            Claim reloadedC2 = reloadedClaims.findById("C2");
            assertTrue(Claim.STATUS_COMPLETED.equals(reloadedC2.getStatus()), "C2 status mismatch.");
            assertTrue(completedClaim.getThanksMessage().equals(reloadedC2.getThanksMessage()), "C2 thanksMessage mismatch.");
            assertTrue("dtc".equals(reloadedC2.getCollectedLocation()), "C2 collectedLocation mismatch.");
            assertTrue(completedClaim.getCompletedAt() == reloadedC2.getCompletedAt(), "C2 completedAt timestamp mismatch.");
            System.out.println("[PASS] Restored C2 (COMPLETED, collectedLocation=" + reloadedC2.getCollectedLocation()
                    + ", thanksMessage round-tripped cleanly).");

            // Verify sequence counters synced cleanly without colliding with loaded IDs
            String nextLostId = reloadedItems.generateNextId(Item.TYPE_LOST);
            String nextFoundId = reloadedItems.generateNextId(Item.TYPE_FOUND);
            String nextClaimId = reloadedClaims.generateNextId();
            assertTrue("L2".equals(nextLostId), "Expected next LOST ID L2, got " + nextLostId);
            assertTrue("F2".equals(nextFoundId), "Expected next FOUND ID F2, got " + nextFoundId);
            assertTrue("C3".equals(nextClaimId), "Expected next CLAIM ID C3, got " + nextClaimId);
            System.out.println("[PASS] Sequence counters synchronized cleanly: next IDs = "
                    + nextLostId + ", " + nextFoundId + ", " + nextClaimId + ".\n");

            // -----------------------------------------------------------------
            // 3. Administrative Recovery Report Generation
            // -----------------------------------------------------------------
            System.out.println("--- 3. Generating & Persisting Recovery Report ---");
            ReportGenerator reportGenerator = new ReportGenerator();
            String formattedReport = reportGenerator.generateAndSaveReport(reloadedItems, reloadedClaims, TEST_DATA_DIR);
            System.out.println(formattedReport);

            Path reportPath = Paths.get(TEST_DATA_DIR, ReportGenerator.REPORT_FILE_NAME);
            assertTrue(Files.exists(reportPath), "recovery_reports.txt was not created.");
            String firstLine = readFirstNonBlankLine(reportPath);
            assertTrue(firstLine != null && FileManager.splitByDelimiter(firstLine, '|').length == 10,
                    "recovery_reports.txt format invalid.");
            System.out.println("\n[PASS] Verified " + reportPath + " written with 10 pipe-delimited columns.");

            System.out.println("\n=================================================================");
            System.out.println("  ALL PHASE 3 CHECKS COMPLETED SUCCESSFULLY");
            System.out.println("=================================================================");
        } catch (IOException | InvalidInputException | InvalidClaimException | ItemNotFoundException | StorageFullException e) {
            System.err.println("Phase 3 test failed: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private static void cleanTestDirectory(String dirName) throws IOException {
        Path dir = Paths.get(dirName);
        if (!Files.exists(dir)) {
            return;
        }
        String[] managedFiles = {
            "students.txt", "students.txt.tmp",
            "admins.txt", "admins.txt.tmp",
            "items.txt", "items.txt.tmp",
            "claims.txt", "claims.txt.tmp",
            ReportGenerator.REPORT_FILE_NAME
        };
        for (int i = 0; i < managedFiles.length; i++) {
            Files.deleteIfExists(dir.resolve(managedFiles[i]));
        }
    }

    private static String readFirstNonBlankLine(Path filePath) throws IOException {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(filePath.toFile()), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.trim().isEmpty()) {
                    return line;
                }
            }
        }
        return null;
    }

    private static void assertTrue(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException("Assertion failed: " + message);
        }
    }
}
