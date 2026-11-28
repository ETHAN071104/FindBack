package com.um.findback.cli;

import com.um.findback.ai.SearchOutcome;
import com.um.findback.exception.InvalidClaimException;
import com.um.findback.exception.InvalidInputException;
import com.um.findback.exception.ItemNotFoundException;
import com.um.findback.exception.StorageFullException;
import com.um.findback.model.Claim;
import com.um.findback.model.Item;
import com.um.findback.model.Match;
import com.um.findback.model.User;
import com.um.findback.persistence.FileManager;
import com.um.findback.service.AIService;
import com.um.findback.service.ClaimService;
import com.um.findback.service.ItemService;
import com.um.findback.service.MatchService;
import com.um.findback.service.ReportGenerator;
import com.um.findback.service.UserService;
import com.um.findback.util.CampusCatalog;

import java.io.IOException;
import java.time.LocalDate;
import java.util.Scanner;

/**
 * Interactive console menu manager for UM FindBack.
 * Uses {@link Scanner} solely for reading standard input, delegates all operations
 * to the Phase 2–4 services, persists after every mutation, and cleanly handles
 * all checked custom exceptions.
 */
public class MenuManager {

    private final UserService userService;
    private final ItemService itemService;
    private final ClaimService claimService;
    private final MatchService matchService;
    private final AIService aiService;
    private final FileManager fileManager;
    private final ReportGenerator reportGenerator;
    private final String dataDir;

    private User activeUser;

    /**
     * Constructs a MenuManager wired to all backend services.
     *
     * @param userService     user storage service
     * @param itemService     item storage service
     * @param claimService    claim workflow service
     * @param matchService    Recovery Radar service
     * @param aiService       AI assistant service
     * @param fileManager     persistence manager
     * @param reportGenerator recovery report generator
     * @param dataDir         data directory path for saving reports
     */
    public MenuManager(
            UserService userService,
            ItemService itemService,
            ClaimService claimService,
            MatchService matchService,
            AIService aiService,
            FileManager fileManager,
            ReportGenerator reportGenerator,
            String dataDir
    ) {
        this.userService = userService;
        this.itemService = itemService;
        this.claimService = claimService;
        this.matchService = matchService;
        this.aiService = aiService;
        this.fileManager = fileManager;
        this.reportGenerator = reportGenerator;
        this.dataDir = (dataDir == null || dataDir.trim().isEmpty()) ? FileManager.DEFAULT_DATA_DIR : dataDir.trim();
    }

    /**
     * Launches the interactive console menu loop until the user chooses Exit.
     */
    public void start() {
        Scanner scanner = new Scanner(System.in);
        selectInitialUser();

        boolean running = true;
        while (running) {
            printHeader();
            if (activeUser.canModerateClaims()) {
                running = handleAdminMenu(scanner);
            } else {
                running = handleStudentMenu(scanner);
            }
        }
        System.out.println("Goodbye! All UM FindBack data has been saved.");
    }

    private void selectInitialUser() {
        try {
            activeUser = userService.findById("A");
        } catch (ItemNotFoundException e) {
            User[] all = userService.getAllUsers();
            if (all.length > 0) {
                activeUser = all[0];
            }
        }
    }

    private void printHeader() {
        System.out.println("\n==================================================");
        System.out.println("  UM FindBack Console | Active User: "
                + activeUser.getName() + " (" + activeUser.getUserId() + " - " + activeUser.getRole() + ")");
        System.out.println("==================================================");
    }

    private boolean handleStudentMenu(Scanner scanner) {
        System.out.println("1. Report Lost Item");
        System.out.println("2. Report Found Item");
        System.out.println("3. Browse Public Found Items");
        System.out.println("4. AI Natural-Language Search");
        System.out.println("5. View Recovery Radar Matches for My Lost Item");
        System.out.println("6. Submit Ownership Claim");
        System.out.println("7. Manage Handover (Propose / Accept / 6-Digit Code / Thanks)");
        System.out.println("8. Switch Active User");
        System.out.println("0. Exit");
        System.out.print("Select option: ");

        String choice = readLine(scanner);
        if (choice == null) {
            return false;
        }
        switch (choice) {
            case "1":
                handleReportItem(scanner, Item.TYPE_LOST);
                break;
            case "2":
                handleReportItem(scanner, Item.TYPE_FOUND);
                break;
            case "3":
                handleBrowsePublicFound(scanner);
                break;
            case "4":
                handleAiSearch(scanner);
                break;
            case "5":
                handleViewRadarMatches(scanner);
                break;
            case "6":
                handleSubmitClaim(scanner);
                break;
            case "7":
                handleManageHandover(scanner);
                break;
            case "8":
                handleSwitchUser(scanner);
                break;
            case "0":
                return false;
            default:
                System.out.println("Invalid option. Please try again.");
                break;
        }
        return true;
    }

    private boolean handleAdminMenu(Scanner scanner) {
        System.out.println("1. Review Pending Claims (Approve / Reject)");
        System.out.println("2. Take Down Item Report");
        System.out.println("3. Generate Recovery Report");
        System.out.println("4. View All Reports & Claims Summary");
        System.out.println("5. Switch Active User");
        System.out.println("0. Exit");
        System.out.print("Select option: ");

        String choice = readLine(scanner);
        if (choice == null) {
            return false;
        }
        switch (choice) {
            case "1":
                handleReviewPendingClaims(scanner);
                break;
            case "2":
                handleTakeDownReport(scanner);
                break;
            case "3":
                handleGenerateReport();
                break;
            case "4":
                handleAdminOverview();
                break;
            case "5":
                handleSwitchUser(scanner);
                break;
            case "0":
                return false;
            default:
                System.out.println("Invalid option. Please try again.");
                break;
        }
        return true;
    }

    private void handleSwitchUser(Scanner scanner) {
        System.out.println("\n--- Switch Active User ---");
        System.out.println("Quick demo accounts: A (Aisyah - Student), B (Wei Jie - Student), D (Daniel - Student), admin (Campus Admin - Admin)");
        User[] users = userService.getAllUsers();
        System.out.print("All registered IDs: ");
        for (int i = 0; i < users.length; i++) {
            if (i > 0) {
                System.out.print(", ");
            }
            System.out.print(users[i].getUserId() + " (" + users[i].getName() + ")");
        }
        System.out.println();
        System.out.print("Enter User ID: ");
        String targetId = readLine(scanner);
        if (targetId == null || targetId.isEmpty()) {
            return;
        }
        try {
            activeUser = userService.findById(targetId);
            System.out.println("Switched to " + activeUser.getName() + " [" + activeUser.getRole() + "].");
        } catch (ItemNotFoundException e) {
            System.out.println("[Error] " + e.getMessage());
        }
    }

    private void handleReportItem(Scanner scanner, String reportType) {
        System.out.println("\n--- Report " + reportType + " Item ---");
        try {
            System.out.print("Sub-category (e.g., Calculator, Water bottle, Umbrella, Earphones, Wallet): ");
            String subCategory = readLine(scanner);

            System.out.print("Item title (optional, press Enter to skip): ");
            String name = readLine(scanner);

            System.out.print("Brand (optional, press Enter to skip): ");
            String brand = readLine(scanner);

            System.out.print("Colour(s) comma-separated (e.g., Black,Silver): ");
            String colorInput = readLine(scanner);

            System.out.print(Item.TYPE_LOST.equals(reportType)
                    ? "Candidate location(s) comma-separated (e.g., main-library,fsktm or MM5): "
                    : "Found location (e.g., library-entrance, fsktm, dtc, MM5): ");
            String locInput = readLine(scanner);

            String today = LocalDate.now().toString();
            System.out.print("Date from (YYYY-MM-DD, Enter for " + today + "): ");
            String dateFrom = readLine(scanner);
            if (dateFrom == null || dateFrom.isEmpty()) {
                dateFrom = today;
            }

            String dateTo = dateFrom;
            if (Item.TYPE_LOST.equals(reportType)) {
                System.out.print("Date to (YYYY-MM-DD, Enter for " + dateFrom + "): ");
                String rawTo = readLine(scanner);
                if (rawTo != null && !rawTo.isEmpty()) {
                    dateTo = rawTo;
                }
            }

            System.out.print(Item.TYPE_FOUND.equals(reportType)
                    ? "Private description (visible to Admin only for verification): "
                    : "Optional description / distinguishing details: ");
            String desc = readLine(scanner);

            String newId = itemService.generateNextId(reportType);
            Item item = new Item(newId, reportType, activeUser.getUserId(), subCategory, dateFrom, dateTo);
            item.setName(name);
            item.setBrand(brand);
            item.setDescription(desc);

            if (colorInput != null && !colorInput.isEmpty()) {
                String[] parts = FileManager.splitByDelimiter(colorInput, ',');
                for (int i = 0; i < parts.length; i++) {
                    if (!parts[i].trim().isEmpty()) {
                        item.addColor(parts[i].trim());
                    }
                }
            }
            if (locInput != null && !locInput.isEmpty()) {
                String[] parts = FileManager.splitByDelimiter(locInput, ',');
                for (int i = 0; i < parts.length; i++) {
                    String rawLoc = parts[i].trim();
                    if (!rawLoc.isEmpty()) {
                        String resolved = CampusCatalog.resolveLocationId(rawLoc);
                        item.addLocation(resolved != null ? resolved : rawLoc);
                    }
                }
            }

            itemService.addItem(item);
            saveState();
            System.out.println("[OK] Submitted " + reportType + " report " + item.getId()
                    + " (" + item.getDisplayTitle() + ").");
        } catch (InvalidInputException | StorageFullException | IOException e) {
            System.out.println("[Error] " + e.getMessage());
        }
    }

    private void handleBrowsePublicFound(Scanner scanner) {
        System.out.println("\n--- Browse Public Found Items ---");
        System.out.print("Keyword filter (optional, Enter for all): ");
        String kw = readLine(scanner);
        System.out.print("Category or group filter (optional, Enter for all): ");
        String cat = readLine(scanner);
        System.out.print("Location filter (optional, e.g., fsktm or MM5, Enter for all): ");
        String loc = readLine(scanner);

        String[] locs = (loc != null && !loc.isEmpty()) ? new String[] { loc } : null;
        int locCount = (locs != null) ? 1 : 0;

        Item[] found = itemService.searchPublicFoundItems(
                kw, cat, null, 0, locs, locCount, -1, claimService);
        if (found.length == 0) {
            System.out.println("No active public found items match your filters.");
            return;
        }
        System.out.println("Found " + found.length + " public item(s) [private details masked]:");
        for (int i = 0; i < found.length; i++) {
            Item it = found[i];
            String place = it.getLocationCount() > 0 ? CampusCatalog.getLocationName(it.getLocations()[0]) : "Unknown";
            System.out.println("  [" + it.getId() + "] " + it.getDisplayTitle()
                    + " | Category=" + it.getSubCategory()
                    + (it.getBrand().isEmpty() ? "" : " | Brand=" + it.getBrand())
                    + " | Place=" + place
                    + " | Date=" + it.getDateFrom());
        }
    }

    private void handleAiSearch(Scanner scanner) {
        System.out.println("\n--- AI Natural-Language Search ---");
        System.out.print("Describe what you lost (e.g., 'I lost my black bottle in MM5'): ");
        String query = readLine(scanner);
        SearchOutcome outcome = aiService.naturalLanguageSearch(query, itemService, claimService);

        System.out.println("Interpretation: " + outcome.getExplanation());
        Item[] items = outcome.getMatchedItems();
        if (items.length == 0) {
            System.out.println("No matching public found items right now.");
            return;
        }
        for (int i = 0; i < items.length; i++) {
            Item it = items[i];
            String place = it.getLocationCount() > 0 ? CampusCatalog.getLocationName(it.getLocations()[0]) : "Unknown";
            System.out.println("  [" + it.getId() + "] " + it.getDisplayTitle()
                    + " | Place=" + place + " | Date=" + it.getDateFrom());
        }
    }

    private void handleViewRadarMatches(Scanner scanner) {
        System.out.println("\n--- Recovery Radar Matches ---");
        Item[] mine = itemService.getItemsByOwner(activeUser.getUserId());
        int lostCount = 0;
        for (int i = 0; i < mine.length; i++) {
            if (Item.TYPE_LOST.equals(mine[i].getReportType()) && Item.STATUS_ACTIVE.equals(mine[i].getStatus())) {
                System.out.println("  [" + mine[i].getId() + "] " + mine[i].getDisplayTitle()
                        + " (" + mine[i].getDateFrom() + ".." + mine[i].getDateTo() + ")");
                lostCount++;
            }
        }
        if (lostCount == 0) {
            System.out.println("You have no ACTIVE lost item reports.");
            return;
        }
        System.out.print("Enter your Lost Report ID: ");
        String lostId = readLine(scanner);
        try {
            Item lostItem = itemService.findById(lostId);
            if (!lostItem.getOwnerId().equals(activeUser.getUserId()) || !Item.TYPE_LOST.equals(lostItem.getReportType())) {
                System.out.println("[Error] That is not one of your LOST item reports.");
                return;
            }
            Match[] matches = matchService.findMatchesForLostItem(lostItem, itemService, claimService, false);
            if (matches.length == 0) {
                System.out.println("No candidate matches (>= 50%) found yet. Radar will keep watching.");
                return;
            }
            for (int i = 0; i < matches.length; i++) {
                Match m = matches[i];
                Item foundItem = itemService.findById(m.getFoundItemId());
                System.out.println("  Match #" + (i + 1) + ": [" + foundItem.getId() + "] "
                        + foundItem.getDisplayTitle() + " -> " + m.getScorePercent() + "% (" + m.getMatchLabel() + ")");
                String[] reasons = m.getReasons();
                for (int r = 0; r < reasons.length; r++) {
                    System.out.println("      - " + reasons[r]);
                }
            }
        } catch (ItemNotFoundException e) {
            System.out.println("[Error] " + e.getMessage());
        }
    }

    private void handleSubmitClaim(Scanner scanner) {
        System.out.println("\n--- Submit Ownership Claim ---");
        try {
            System.out.print("Found Item ID to claim (e.g., F1): ");
            String foundId = readLine(scanner);
            System.out.print("Linked Lost Item ID (optional, Enter to skip): ");
            String lostId = readLine(scanner);
            System.out.print("Identifying mark(s) comma-separated (e.g., Sticker,Scratch or damage; Enter if none): ");
            String marksInput = readLine(scanner);
            boolean noMarks = (marksInput == null || marksInput.isEmpty());
            System.out.print("Private ownership evidence description: ");
            String evidence = readLine(scanner);
            if (noMarks && (evidence == null || evidence.isEmpty())) {
                evidence = "No unique marks declared";
            }

            String claimId = claimService.generateNextId();
            Claim claim = new Claim(claimId, foundId, lostId, activeUser.getUserId(), noMarks, evidence, "");
            if (!noMarks) {
                String[] parts = FileManager.splitByDelimiter(marksInput, ',');
                for (int i = 0; i < parts.length; i++) {
                    if (!parts[i].trim().isEmpty()) {
                        claim.addMark(parts[i].trim());
                    }
                }
            }
            claimService.submitClaim(claim, itemService);
            saveState();
            System.out.println("[OK] Claim " + claim.getId() + " submitted for admin verification.");
        } catch (InvalidInputException | InvalidClaimException | ItemNotFoundException | StorageFullException | IOException e) {
            System.out.println("[Error] " + e.getMessage());
        }
    }

    private void handleManageHandover(Scanner scanner) {
        System.out.println("\n--- Manage Handover ---");
        Claim[] all = claimService.getAllClaims();
        int shown = 0;
        for (int i = 0; i < all.length; i++) {
            Claim c = all[i];
            if (!Claim.STATUS_APPROVED.equals(c.getStatus()) && !Claim.STATUS_COMPLETED.equals(c.getStatus())) {
                continue;
            }
            try {
                Item f = itemService.findById(c.getFoundId());
                boolean isClaimant = c.getClaimantId().equals(activeUser.getUserId());
                boolean isFinder = f.getOwnerId().equals(activeUser.getUserId());
                if (isClaimant || isFinder) {
                    System.out.println("  [" + c.getId() + "] " + f.getDisplayTitle()
                            + " | Role=" + (isClaimant ? "Owner" : "Finder")
                            + " | Status=" + c.getStatus()
                            + (isClaimant && Claim.STATUS_APPROVED.equals(c.getStatus()) ? " | Code=" + c.getHandoverCode() : "")
                            + (c.getProposalLocation().isEmpty() ? " | No meeting yet"
                                    : " | Meeting=" + CampusCatalog.getLocationName(c.getProposalLocation())
                                            + " " + c.getProposalDate() + " " + c.getProposalTime()
                                            + (c.isProposalConfirmed() ? " [CONFIRMED]" : " [Awaiting reply]")));
                    shown++;
                }
            } catch (ItemNotFoundException ignored) {
                // Skip orphaned claim references
            }
        }
        if (shown == 0) {
            System.out.println("No approved or completed handovers involving you.");
            return;
        }

        System.out.print("Enter Claim ID: ");
        String claimId = readLine(scanner);
        System.out.println("Action: 1=Propose/Reschedule Meeting, 2=Accept Proposal, 3=Enter 6-Digit Handover Code (Finder), 4=Send Thank-You (Owner)");
        System.out.print("Select action: ");
        String action = readLine(scanner);

        try {
            if ("1".equals(action)) {
                System.out.print("Campus meeting spot (e.g., library-entrance, dtc, fsktm, student-centre): ");
                String loc = readLine(scanner);
                System.out.print("Meeting date (YYYY-MM-DD): ");
                String date = readLine(scanner);
                System.out.print("Meeting time (HH:mm): ");
                String time = readLine(scanner);
                claimService.proposeMeeting(claimId, activeUser.getUserId(), itemService, loc, date, time);
                saveState();
                System.out.println("[OK] Meeting proposal sent.");
            } else if ("2".equals(action)) {
                claimService.acceptProposal(claimId, activeUser.getUserId(), itemService);
                saveState();
                System.out.println("[OK] Meeting proposal confirmed.");
            } else if ("3".equals(action)) {
                System.out.print("Enter owner's 6-digit handover code: ");
                String code = readLine(scanner);
                claimService.confirmHandover(claimId, activeUser.getUserId(), code, itemService);
                saveState();
                System.out.println("[OK] Handover verified! Claim COMPLETED and item(s) marked RECOVERED.");
            } else if ("4".equals(action)) {
                System.out.print("Enter thank-you message: ");
                String msg = readLine(scanner);
                claimService.submitThanks(claimId, activeUser.getUserId(), msg);
                saveState();
                System.out.println("[OK] Thank-you message saved.");
            } else {
                System.out.println("Cancelled.");
            }
        } catch (InvalidInputException | InvalidClaimException | ItemNotFoundException | IOException e) {
            System.out.println("[Error] " + e.getMessage());
        }
    }

    private void handleReviewPendingClaims(Scanner scanner) {
        System.out.println("\n--- Pending Claims Queue ---");
        Claim[] pending = claimService.getClaimsByStatus(Claim.STATUS_PENDING);
        if (pending.length == 0) {
            System.out.println("No claims pending review.");
            return;
        }
        for (int i = 0; i < pending.length; i++) {
            Claim c = pending[i];
            try {
                Item f = itemService.findById(c.getFoundId());
                System.out.println("  [" + c.getId() + "] Found=" + f.getId() + " (" + f.getDisplayTitle()
                        + ") | Claimant=" + c.getClaimantId());
                System.out.println("      Finder Private Desc : " + f.getDescription());
                System.out.println("      Claimant Evidence   : " + c.getEvidenceText());
            } catch (ItemNotFoundException ignored) {
                System.out.println("  [" + c.getId() + "] Found=" + c.getFoundId() + " (item missing)");
            }
        }
        System.out.print("Enter Claim ID to moderate (Enter to cancel): ");
        String claimId = readLine(scanner);
        if (claimId == null || claimId.isEmpty()) {
            return;
        }
        System.out.print("Decision (A=Approve, R=Reject): ");
        String decision = readLine(scanner);
        try {
            if ("A".equalsIgnoreCase(decision)) {
                Claim approved = claimService.approveClaim(claimId, activeUser);
                saveState();
                System.out.println("[OK] Claim " + approved.getId()
                        + " APPROVED. 6-digit handover code: " + approved.getHandoverCode());
            } else if ("R".equalsIgnoreCase(decision)) {
                System.out.print("Rejection reason: ");
                String reason = readLine(scanner);
                System.out.print("Optional note: ");
                String note = readLine(scanner);
                claimService.rejectClaim(claimId, activeUser, reason, note);
                saveState();
                System.out.println("[OK] Claim " + claimId + " REJECTED.");
            } else {
                System.out.println("Cancelled.");
            }
        } catch (InvalidInputException | InvalidClaimException | ItemNotFoundException | IOException e) {
            System.out.println("[Error] " + e.getMessage());
        }
    }

    private void handleTakeDownReport(Scanner scanner) {
        System.out.println("\n--- Take Down Item Report ---");
        Item[] items = itemService.getAllItems();
        int activeCount = 0;
        for (int i = 0; i < items.length; i++) {
            if (Item.STATUS_ACTIVE.equals(items[i].getStatus())) {
                System.out.println("  [" + items[i].getId() + "] " + items[i].getReportType()
                        + " | " + items[i].getDisplayTitle() + " | Owner=" + items[i].getOwnerId());
                activeCount++;
            }
        }
        if (activeCount == 0) {
            System.out.println("No ACTIVE reports available.");
            return;
        }
        System.out.print("Enter Report ID to take down: ");
        String itemId = readLine(scanner);
        System.out.print("Moderation reason: ");
        String reason = readLine(scanner);
        try {
            itemService.takeDownItem(itemId, activeUser, reason, claimService);
            saveState();
            System.out.println("[OK] Report " + itemId + " taken down and open claims closed.");
        } catch (InvalidInputException | ItemNotFoundException | IOException e) {
            System.out.println("[Error] " + e.getMessage());
        }
    }

    private void handleGenerateReport() {
        System.out.println();
        try {
            String summary = reportGenerator.generateAndSaveReport(itemService, claimService, dataDir);
            System.out.println(summary);
        } catch (IOException e) {
            System.out.println("[Error] Failed to generate report: " + e.getMessage());
        }
    }

    private void handleAdminOverview() {
        System.out.println("\n--- All Reports (" + itemService.getItemCount() + ") ---");
        Item[] items = itemService.getAllItems();
        for (int i = 0; i < items.length; i++) {
            System.out.println("  " + items[i]);
        }
        System.out.println("\n--- All Claims (" + claimService.getClaimCount() + ") ---");
        Claim[] claims = claimService.getAllClaims();
        for (int i = 0; i < claims.length; i++) {
            System.out.println("  " + claims[i]);
        }
    }

    private void saveState() throws IOException {
        fileManager.saveAll(userService, itemService, claimService);
    }

    private static String readLine(Scanner scanner) {
        if (!scanner.hasNextLine()) {
            return null;
        }
        return scanner.nextLine().trim();
    }
}
