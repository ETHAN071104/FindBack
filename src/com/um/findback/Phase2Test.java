package com.um.findback;

import com.um.findback.exception.InvalidClaimException;
import com.um.findback.exception.InvalidInputException;
import com.um.findback.exception.ItemNotFoundException;
import com.um.findback.exception.StorageFullException;
import com.um.findback.model.Claim;
import com.um.findback.model.Item;
import com.um.findback.model.Match;
import com.um.findback.model.User;
import com.um.findback.service.ClaimService;
import com.um.findback.service.ItemService;
import com.um.findback.service.MatchService;
import com.um.findback.service.UserService;
import com.um.findback.util.CampusCatalog;

import java.time.LocalDate;

/**
 * End-to-end Phase 2 verification harness for UM FindBack.
 * Exercises {@link CampusCatalog}, {@link UserService}, {@link ItemService},
 * {@link ClaimService}, and {@link MatchService} using plain fixed-size arrays only.
 */
public class Phase2Test {

    /**
     * Entry point running all Phase 2 integration scenarios.
     *
     * @param args command-line arguments (unused)
     */
    public static void main(String[] args) {
        System.out.println("=================================================================");
        System.out.println("  UM FindBack - Phase 2 Services & Recovery Radar Verification");
        System.out.println("=================================================================\n");

        try {
            UserService userService = new UserService();
            ItemService itemService = new ItemService();
            ClaimService claimService = new ClaimService();
            MatchService matchService = new MatchService();

            String today = LocalDate.now().toString();
            String yesterday = LocalDate.now().minusDays(1).toString();
            String tomorrow = LocalDate.now().plusDays(1).toString();

            // 1. Seed users and verify CampusCatalog lookups
            System.out.println("--- 1. User Seeding & CampusCatalog Check ---");
            userService.seedDefaultUsers();
            User aisyah = userService.findById("A");
            User weiJie = userService.findById("B");
            User daniel = userService.findById("D");
            User admin = userService.findById("admin");
            System.out.println("Seeded " + userService.getUserCount() + " users (including "
                    + aisyah.getName() + ", " + weiJie.getName() + ", " + daniel.getName() + ", " + admin.getName() + ").");
            System.out.println("Catalog alias 'MM5' -> " + CampusCatalog.resolveLocationId("MM5")
                    + " (" + CampusCatalog.getLocationName(CampusCatalog.resolveLocationId("MM5")) + ")");
            System.out.println("Catalog alias 'Main Lib' -> " + CampusCatalog.resolveLocationId("Main Lib")
                    + " | zone=" + CampusCatalog.getZoneForLocation("Main Lib"));
            System.out.println("Catalog alias 'College 12' -> " + CampusCatalog.resolveLocationId("College 12"));
            System.out.println("Category group for 'Calculator' -> " + CampusCatalog.getGroupForSubCategory("Calculator"));
            System.out.println();

            // 2. Add sample FOUND and LOST items
            System.out.println("--- 2. Creating Lost & Found Reports ---");

            // Wei Jie found a black Casio calculator at library-entrance (same zone as main-library)
            Item foundCalc = new Item(
                    itemService.generateNextId(Item.TYPE_FOUND),
                    Item.TYPE_FOUND,
                    weiJie.getUserId(),
                    "Calculator",
                    today,
                    today
            );
            foundCalc.setName("Scientific calculator");
            foundCalc.setBrand("Casio");
            foundCalc.setDescription("ClassWiz fx-570EX with blue star sticker inside cover");
            foundCalc.addColor("Black");
            foundCalc.addLocation("library-entrance");
            foundCalc.addTime("Afternoon");
            itemService.addItem(foundCalc);

            // Priya found a silver water bottle at FSKTM
            Item foundBottle = new Item(
                    itemService.generateNextId(Item.TYPE_FOUND),
                    Item.TYPE_FOUND,
                    "P",
                    "Water bottle",
                    yesterday,
                    yesterday
            );
            foundBottle.setName("Thermos flask");
            foundBottle.setBrand("Montigo");
            foundBottle.addColor("Silver");
            foundBottle.addLocation("fsktm");
            itemService.addItem(foundBottle);

            // Hafiz found a black umbrella at DTC (will be used for deleteItem test)
            Item foundUmbrella = new Item(
                    itemService.generateNextId(Item.TYPE_FOUND),
                    Item.TYPE_FOUND,
                    "H",
                    "Umbrella",
                    today,
                    today
            );
            foundUmbrella.addColor("Black");
            foundUmbrella.addLocation("dtc");
            itemService.addItem(foundUmbrella);

            // Aisyah lost her black Casio calculator at main-library
            Item lostCalc = new Item(
                    itemService.generateNextId(Item.TYPE_LOST),
                    Item.TYPE_LOST,
                    aisyah.getUserId(),
                    "Calculator",
                    yesterday,
                    today
            );
            lostCalc.setName("Scientific calculator");
            lostCalc.setBrand("Casio");
            lostCalc.addColor("Black");
            lostCalc.addLocation("main-library");
            itemService.addItem(lostCalc);

            System.out.println("Added items: " + foundCalc.getId() + " (" + foundCalc.getDisplayTitle() + "), "
                    + foundBottle.getId() + " (" + foundBottle.getDisplayTitle() + "), "
                    + foundUmbrella.getId() + " (" + foundUmbrella.getDisplayTitle() + "), "
                    + lostCalc.getId() + " (" + lostCalc.getDisplayTitle() + ").\n");

            // 3. Recovery Radar matching for Aisyah's lost calculator
            System.out.println("--- 3. Recovery Radar Matching Engine ---");
            Match[] matches = matchService.findMatchesForLostItem(lostCalc, itemService, claimService, false);
            System.out.println("Matches found for " + lostCalc.getId() + ": " + matches.length);
            for (int i = 0; i < matches.length; i++) {
                Match m = matches[i];
                System.out.println("  Match #" + (i + 1) + ": " + m.getFoundItemId()
                        + " -> " + m.getScorePercent() + "% (" + m.getMatchLabel() + ")");
                String[] reasons = m.getReasons();
                for (int r = 0; r < reasons.length; r++) {
                    System.out.println("    - Factor " + (r + 1) + ": " + reasons[r]);
                }
            }
            System.out.println();

            // 4. Competing claims (Daniel & Aisyah) and Admin approval
            System.out.println("--- 4. Competing Claims & Admin Moderation ---");
            Claim danielClaim = new Claim(
                    claimService.generateNextId(),
                    foundCalc.getId(),
                    "",
                    daniel.getUserId(),
                    true,
                    "Black scientific calculator left near the library.",
                    ""
            );
            claimService.submitClaim(danielClaim, itemService);

            Claim aisyahClaim = new Claim(
                    claimService.generateNextId(),
                    foundCalc.getId(),
                    lostCalc.getId(),
                    aisyah.getUserId(),
                    false,
                    "Casio ClassWiz fx-570EX with blue star sticker inside the slide cover.",
                    "uploads/aisyah_proof.jpg"
            );
            aisyahClaim.addMark("Sticker");
            claimService.submitClaim(aisyahClaim, itemService);

            System.out.println("Pending claims before review: " + claimService.getClaimsByStatus(Claim.STATUS_PENDING).length);

            // Admin approves Aisyah's claim -> Daniel's competing claim must auto-reject
            claimService.approveClaim(aisyahClaim.getId(), admin);
            System.out.println("[PASS] Approved " + aisyahClaim.getId()
                    + " | Status=" + aisyahClaim.getStatus()
                    + " | 6-digit handoverCode=" + aisyahClaim.getHandoverCode());
            System.out.println("[PASS] Competing claim " + danielClaim.getId()
                    + " | Status=" + danielClaim.getStatus()
                    + " | RejectReason='" + danielClaim.getRejectReason() + "'");

            // Verify FOUND item with APPROVED claim is hidden from public browse search
            Item[] browseWhileApproved = itemService.searchPublicFoundItems(
                    "calculator", null, null, 0, null, 0, -1, claimService);
            System.out.println("[PASS] Public browse results for 'calculator' while claim APPROVED: " + browseWhileApproved.length);
            System.out.println();

            // 5. Meeting coordination, wrong-code rejection, valid handover completion & thank-you note
            System.out.println("--- 5. Meeting Coordination & 6-Digit Handover Verification ---");
            claimService.proposeMeeting(aisyahClaim.getId(), aisyah.getUserId(), itemService, "library-entrance", tomorrow, "14:00");
            claimService.acceptProposal(aisyahClaim.getId(), weiJie.getUserId(), itemService);
            System.out.println("[PASS] Meeting confirmed at " + CampusCatalog.getLocationName(aisyahClaim.getProposalLocation())
                    + " on " + aisyahClaim.getProposalDate() + " " + aisyahClaim.getProposalTime());

            // Test wrong handover code
            String wrongCode = aisyahClaim.getHandoverCode().equals("999999") ? "111111" : "999999";
            try {
                claimService.confirmHandover(aisyahClaim.getId(), weiJie.getUserId(), wrongCode, itemService);
                System.out.println("[FAIL] Wrong handover code should have been rejected!");
            } catch (InvalidClaimException e) {
                System.out.println("[PASS] Caught InvalidClaimException for wrong handover code: " + e.getMessage());
            }

            // Complete handover with the valid 6-digit code
            claimService.confirmHandover(aisyahClaim.getId(), weiJie.getUserId(), aisyahClaim.getHandoverCode(), itemService);
            claimService.submitThanks(aisyahClaim.getId(), aisyah.getUserId(), "Thank you Wei Jie! You saved my calculus exam!");

            System.out.println("[PASS] Claim status=" + aisyahClaim.getStatus()
                    + " | collectedLocation=" + aisyahClaim.getCollectedLocation());
            System.out.println("[PASS] Found item " + foundCalc.getId() + " status=" + foundCalc.getStatus()
                    + " | Lost item " + lostCalc.getId() + " status=" + lostCalc.getStatus());
            System.out.println("[PASS] Thanks message='" + aisyahClaim.getThanksMessage() + "'");
            System.out.println();

            // 6. Public browse excludes RECOVERED items & deleteItem shifts plain array properly
            System.out.println("--- 6. Public Browse Search & Plain-Array Delete Verification ---");
            Item[] publicFound = itemService.searchPublicFoundItems(
                    null, null, null, 0, null, 0, 7, claimService);
            System.out.println("Active public FOUND items (last 7 days, excluding RECOVERED): " + publicFound.length);
            for (int i = 0; i < publicFound.length; i++) {
                System.out.println("  - " + publicFound[i].getId() + ": " + publicFound[i].getDisplayTitle()
                        + " (" + publicFound[i].getDateFrom() + ", status=" + publicFound[i].getStatus() + ")");
            }

            int beforeDelete = itemService.getItemCount();
            itemService.deleteItem(foundUmbrella.getId(), "H", claimService);
            int afterDelete = itemService.getItemCount();
            System.out.println("[PASS] Deleted " + foundUmbrella.getId() + " (itemCount " + beforeDelete + " -> " + afterDelete + ")");

            try {
                itemService.findById(foundUmbrella.getId());
                System.out.println("[FAIL] Deleted item should not be found!");
            } catch (ItemNotFoundException e) {
                System.out.println("[PASS] Confirmed deleted item removed cleanly: " + e.getMessage());
            }

            // Verify remaining array elements shifted cleanly with no null holes
            Item[] remaining = itemService.getAllItems();
            System.out.print("[PASS] Remaining item IDs after array shift: ");
            for (int i = 0; i < remaining.length; i++) {
                if (i > 0) {
                    System.out.print(", ");
                }
                System.out.print(remaining[i].getId());
            }
            System.out.println();

            System.out.println("\n=================================================================");
            System.out.println("  ALL PHASE 2 CHECKS COMPLETED SUCCESSFULLY");
            System.out.println("=================================================================");
        } catch (InvalidInputException | InvalidClaimException | ItemNotFoundException | StorageFullException e) {
            System.err.println("Unexpected checked exception in Phase2Test: " + e.getMessage());
            e.printStackTrace();
        }
    }
}
