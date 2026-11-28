package com.um.findback;

import com.um.findback.exception.AIServiceException;
import com.um.findback.exception.InvalidClaimException;
import com.um.findback.exception.InvalidInputException;
import com.um.findback.exception.ItemNotFoundException;
import com.um.findback.exception.StorageFullException;
import com.um.findback.model.Admin;
import com.um.findback.model.Claim;
import com.um.findback.model.Item;
import com.um.findback.model.Match;
import com.um.findback.model.Student;
import com.um.findback.model.User;

/**
 * Phase 1 verification harness for UM FindBack.
 * Demonstrates User polymorphism with plain arrays, domain model lifecycle and
 * pipe-delimited serialization, and all 5 checked custom exceptions using plain
 * fixed-size arrays only.
 */
public class Phase1Test {

    /**
     * Entry point executing all Phase 1 verification scenarios.
     *
     * @param args command-line arguments (unused)
     */
    public static void main(String[] args) {
        System.out.println("============================================================");
        System.out.println("  UM FindBack - Phase 1 Foundation & Model Verification");
        System.out.println("============================================================\n");

        try {
            runUserPolymorphismDemo();
            Item[] items = new Item[10];
            int itemCount = runDomainModelDemo(items);
            runExceptionVerification(items, itemCount);

            System.out.println("\n============================================================");
            System.out.println("  ALL PHASE 1 CHECKS COMPLETED SUCCESSFULLY");
            System.out.println("============================================================");
        } catch (Exception e) {
            System.err.println("Unexpected failure during Phase 1 test: " + e.getMessage());
            e.printStackTrace();
        }
    }

    /**
     * Scenario 1: Demonstrates polymorphism across Student and Admin instances
     * stored in a plain fixed-size {@code User[]} array with an explicit counter.
     */
    private static void runUserPolymorphismDemo() throws InvalidInputException {
        System.out.println("--- 1. User Polymorphism Demo (Plain Array) ---");

        User[] users = new User[10];
        int userCount = 0;

        users[userCount++] = new Student("A", "Aisyah");
        users[userCount++] = new Student("B", "Bala", "bala.k@siswa.um.edu.my");
        users[userCount++] = new Admin("admin", "Campus Admin");

        for (int i = 0; i < userCount; i++) {
            User current = users[i];
            System.out.println("User #" + (i + 1) + ": " + current.getName()
                    + " | Role=" + current.getRole()
                    + " | canModerateClaims=" + current.canModerateClaims()
                    + " | canTakeDownReports=" + current.canTakeDownReports());
            System.out.println("  File Record: " + current.toFileRecord());
        }
        System.out.println();
    }

    /**
     * Scenario 2: Exercises Item (FOUND & LOST), Claim lifecycle, and Match models,
     * printing display titles and pipe-delimited serialization records.
     *
     * @param items plain array buffer to store created sample items
     * @return number of items stored in {@code items}
     */
    private static int runDomainModelDemo(Item[] items)
            throws InvalidInputException, StorageFullException, InvalidClaimException {
        System.out.println("--- 2. Domain Models & Serialization Demo ---");
        int itemCount = 0;

        // 2a. Sample FOUND item (Scientific calculator with AI-suggested fields)
        Item foundCalc = new Item("F1", Item.TYPE_FOUND, "B", "Calculator", "2026-11-27", "2026-11-27");
        foundCalc.setName("Scientific calculator");
        foundCalc.setBrand("Casio");
        foundCalc.setDescription("ClassWiz fx-570EX | small sticker on back\nBattery cover slightly loose");
        foundCalc.addColor("Black");
        foundCalc.addColor("Silver");
        foundCalc.addLocation("fsktm");
        foundCalc.addTime("Afternoon");
        foundCalc.addPhotoPath("uploads/f1_front.jpg");
        foundCalc.addAiSuggestedField("subCategory");
        foundCalc.addAiSuggestedField("colors");
        foundCalc.addAiSuggestedField("name");
        foundCalc.addAiSuggestedField("brand");
        foundCalc.addAiSuggestedField("description");
        items[itemCount++] = foundCalc;

        System.out.println("FOUND Item Display Title: " + foundCalc.getDisplayTitle());
        System.out.println("FOUND Item File Record  : " + foundCalc.toFileRecord());

        // 2b. Sample LOST item with multiple candidate locations and hide/restore match check
        Item lostCalc = new Item("L1", Item.TYPE_LOST, "A", "Calculator", "2026-11-26", "2026-11-27");
        lostCalc.setName("Scientific calculator");
        lostCalc.setBrand("Casio");
        lostCalc.setDescription("Has my initials A.R. scratched inside the slide cover");
        lostCalc.addColor("Black");
        lostCalc.addLocation("fsktm");
        lostCalc.addLocation("library-entrance");
        lostCalc.addLocation("dtc");
        lostCalc.addTime("Morning");
        lostCalc.addTime("Afternoon");
        lostCalc.hideMatchId("F9");
        lostCalc.hideMatchId("F10");
        boolean restored = lostCalc.restoreMatchId("F9");
        items[itemCount++] = lostCalc;

        System.out.println("LOST Item Display Title : " + lostCalc.getDisplayTitle());
        System.out.println("LOST Item Restored F9?  : " + restored + " (remaining hidden=" + lostCalc.getHiddenMatchCount() + ")");
        System.out.println("LOST Item File Record   : " + lostCalc.toFileRecord());

        // Verify Multicolour prefix omission in getDisplayTitle()
        Item multiBottle = new Item("F2", Item.TYPE_FOUND, "B", "Water bottle", "2026-11-27", null);
        multiBottle.addColor("Multicolour");
        multiBottle.addLocation("student-centre");
        items[itemCount++] = multiBottle;
        System.out.println("Multicolour Title Check : " + multiBottle.getDisplayTitle());

        // 2c. Sample Claim going through approval, meeting proposal/confirmation, handover, and thanks
        Claim claim = new Claim(
                "C1",
                foundCalc.getId(),
                lostCalc.getId(),
                "A",
                false,
                "Casio fx-570EX with blue star sticker on back and initials A.R. inside cover.",
                "uploads/c1_receipt.jpg"
        );
        claim.addMark("Sticker");
        claim.addMark("Name or initials");

        String handoverCode = Claim.generateHandoverCode();
        claim.approve(handoverCode);
        claim.proposeMeeting("fsktm", "2026-11-29", "14:30", "A");
        claim.confirmMeeting("B");
        claim.completeHandover(handoverCode, "fsktm");
        claim.setThanksMessage("Thank you so much for keeping my calculator safe before finals!");

        System.out.println("Claim Summary           : " + claim);
        System.out.println("Claim File Record       : " + claim.toFileRecord());

        // 2d. Sample Match result for Recovery Radar
        Match radarMatch = new Match(lostCalc.getId(), foundCalc.getId(), 92);
        radarMatch.addReason("Category exact match: Calculator (+35%)");
        radarMatch.addReason("Colour match: Black (+20%)");
        radarMatch.addReason("Location overlap: fsktm (+20%)");
        radarMatch.addReason("Date within lost window 2026-11-26..2026-11-27 (+10%)");
        radarMatch.addReason("Brand exact match: Casio (+7%)");

        System.out.println("Radar Match Result      : " + radarMatch);
        System.out.println();

        return itemCount;
    }

    /**
     * Scenario 3: Explicitly triggers and catches all 5 checked custom exceptions.
     *
     * @param items     plain array of items for lookup testing
     * @param itemCount active count of items in {@code items}
     */
    private static void runExceptionVerification(Item[] items, int itemCount) {
        System.out.println("--- 3. Custom Exception Verification (All 5 Checked Exceptions) ---");

        // 1. StorageFullException (exceeding MAX_PHOTOS = 3)
        try {
            Item photoTest = new Item("F3", Item.TYPE_FOUND, "B", "Backpack", "2026-11-28", "2026-11-28");
            photoTest.addPhotoPath("uploads/p1.jpg");
            photoTest.addPhotoPath("uploads/p2.jpg");
            photoTest.addPhotoPath("uploads/p3.jpg");
            photoTest.addPhotoPath("uploads/p4.jpg");
        } catch (StorageFullException e) {
            System.out.println("[PASS] Caught StorageFullException: " + e.getMessage());
        } catch (InvalidInputException e) {
            System.out.println("[FAIL] Unexpected InvalidInputException: " + e.getMessage());
        }

        // 2. ItemNotFoundException (querying a non-existent report ID)
        try {
            findItemById(items, itemCount, "F999");
        } catch (ItemNotFoundException e) {
            System.out.println("[PASS] Caught ItemNotFoundException: " + e.getMessage());
        }

        // 3. InvalidClaimException (handover attempted before meeting confirmation & bad handover code)
        try {
            Claim pendingHandover = new Claim("C2", "F1", "", "A", true, "Black calculator with loose cover.", "");
            pendingHandover.approve("482910");
            pendingHandover.proposeMeeting("dtc", "2026-11-30", "10:00", "A");
            // Intentionally attempt handover before counterparty confirms meeting
            pendingHandover.completeHandover("482910", "dtc");
        } catch (InvalidClaimException e) {
            System.out.println("[PASS] Caught InvalidClaimException (unconfirmed meeting): " + e.getMessage());
        } catch (InvalidInputException e) {
            System.out.println("[FAIL] Unexpected InvalidInputException: " + e.getMessage());
        }

        try {
            Claim badCodeClaim = new Claim("C3", "F1", "", "A", true, "Black calculator with loose cover.", "");
            badCodeClaim.approve("123456");
            badCodeClaim.proposeMeeting("library-entrance", "2026-11-30", "11:00", "A");
            badCodeClaim.confirmMeeting("B");
            // Intentionally pass wrong 6-digit handover code
            badCodeClaim.completeHandover("999999", "library-entrance");
        } catch (InvalidClaimException e) {
            System.out.println("[PASS] Caught InvalidClaimException (wrong handover code): " + e.getMessage());
        } catch (InvalidInputException e) {
            System.out.println("[FAIL] Unexpected InvalidInputException: " + e.getMessage());
        }

        // 4. InvalidInputException (invalid date format & illegal status transition)
        try {
            new Item("L99", Item.TYPE_LOST, "A", "Umbrella", "28-11-2026", "28-11-2026");
        } catch (InvalidInputException e) {
            System.out.println("[PASS] Caught InvalidInputException (invalid ISO date): " + e.getMessage());
        }

        try {
            Item recoveredItem = new Item("F4", Item.TYPE_FOUND, "B", "Keys", "2026-11-28", "2026-11-28");
            recoveredItem.markRecovered();
            // Illegal transition back from RECOVERED to ACTIVE
            recoveredItem.setStatus(Item.STATUS_ACTIVE);
        } catch (InvalidInputException e) {
            System.out.println("[PASS] Caught InvalidInputException (illegal status transition): " + e.getMessage());
        }

        // 5. AIServiceException (missing API key / failed vision analysis)
        try {
            simulateAiImageAnalysis("", "uploads/f1_front.jpg");
        } catch (AIServiceException e) {
            System.out.println("[PASS] Caught AIServiceException: " + e.getMessage()
                    + (e.getCause() != null ? " (cause: " + e.getCause().getMessage() + ")" : ""));
        }
    }

    /**
     * Plain-array linear search helper demonstrating {@link ItemNotFoundException}.
     */
    private static Item findItemById(Item[] items, int itemCount, String targetId) throws ItemNotFoundException {
        for (int i = 0; i < itemCount; i++) {
            if (items[i] != null && items[i].getId().equals(targetId)) {
                return items[i];
            }
        }
        throw new ItemNotFoundException("No report found with ID '" + targetId + "'.");
    }

    /**
     * Simulated AI vision call demonstrating {@link AIServiceException} with cause chaining.
     */
    private static void simulateAiImageAnalysis(String apiKey, String imagePath) throws AIServiceException {
        if (apiKey == null || apiKey.trim().isEmpty()) {
            IllegalStateException rootCause = new IllegalStateException("Environment variable FINDBACK_AI_API_KEY is unset.");
            throw new AIServiceException("AI image analysis failed for '" + imagePath + "': API key is missing.", rootCause);
        }
    }
}
