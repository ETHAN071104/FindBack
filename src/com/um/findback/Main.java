package com.um.findback;

import com.um.findback.ai.AIHelper;
import com.um.findback.api.ApiServer;
import com.um.findback.cli.MenuManager;
import com.um.findback.exception.InvalidClaimException;
import com.um.findback.exception.InvalidInputException;
import com.um.findback.exception.ItemNotFoundException;
import com.um.findback.exception.StorageFullException;
import com.um.findback.model.Claim;
import com.um.findback.model.Item;
import com.um.findback.persistence.FileManager;
import com.um.findback.service.AIService;
import com.um.findback.service.ClaimService;
import com.um.findback.service.ItemService;
import com.um.findback.service.MatchService;
import com.um.findback.service.ReportGenerator;
import com.um.findback.service.UserService;

import java.io.IOException;
import java.time.LocalDate;

/**
 * Main application entry point for UM FindBack.
 * Loads persisted state from {@code data/}, seeds a realistic Universiti Malaya campus
 * demo dataset on first run, starts the embedded HTTP REST API server, and optionally
 * launches the interactive console {@link MenuManager}.
 */
public class Main {

    private static final int DEFAULT_PORT = 8080;
    private static final String DEFAULT_DATA_DIR = "data";

    /**
     * Application entry point.
     * Supports {@code --port=<num>} (or {@code PORT} environment variable) and {@code --server-only}.
     *
     * @param args optional CLI flags
     */
    public static void main(String[] args) {
        int port = resolvePort(args);
        boolean serverOnly = hasFlag(args, "--server-only");

        try {
            FileManager fileManager = new FileManager(DEFAULT_DATA_DIR);
            UserService userService = new UserService();
            ItemService itemService = new ItemService();
            ClaimService claimService = new ClaimService();
            MatchService matchService = new MatchService();
            AIHelper aiHelper = new AIHelper(DEFAULT_DATA_DIR);
            AIService aiService = new AIService(aiHelper);
            ReportGenerator reportGenerator = new ReportGenerator();

            fileManager.loadAll(userService, itemService, claimService);

            if (itemService.getAllItems().length == 0) {
                seedDemoDataset(itemService, claimService);
                fileManager.saveAll(userService, itemService, claimService);
                System.out.println("[UM FindBack] Seeded initial UM demo dataset into '" + DEFAULT_DATA_DIR + "/'.");
            }

            ApiServer apiServer = new ApiServer(
                    port,
                    userService,
                    itemService,
                    claimService,
                    matchService,
                    aiService,
                    fileManager,
                    reportGenerator,
                    DEFAULT_DATA_DIR,
                    "web",
                    "uploads"
            );
            apiServer.start();

            System.out.println("============================================================");
            System.out.println("  UM FindBack Pure-Java Backend Started");
            System.out.println("  Web / API URL : http://localhost:" + port);
            System.out.println("  Health Check  : http://localhost:" + port + "/api/health");
            System.out.println("  Data Dir      : " + DEFAULT_DATA_DIR + "/");
            System.out.println("============================================================");

            if (serverOnly) {
                final Object keepAliveLock = new Object();
                Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                    System.out.println("\n[UM FindBack] Shutting down HTTP server...");
                    apiServer.stop();
                    synchronized (keepAliveLock) {
                        keepAliveLock.notifyAll();
                    }
                }));
                System.out.println("Running in --server-only mode. Press Ctrl+C to stop.");
                synchronized (keepAliveLock) {
                    try {
                        keepAliveLock.wait();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
            } else {
                MenuManager menu = new MenuManager(
                        userService,
                        itemService,
                        claimService,
                        matchService,
                        aiService,
                        fileManager,
                        reportGenerator,
                        DEFAULT_DATA_DIR
                );
                menu.start();
                apiServer.stop();
            }
        } catch (IOException | InvalidInputException | InvalidClaimException | ItemNotFoundException | StorageFullException e) {
            System.err.println("[UM FindBack ERROR] Failed to start application: " + e.getMessage());
            e.printStackTrace();
        }
    }

    /**
     * Populates a realistic UM campus demo dataset aligned with the FindBack UI prototype
     * and ready for immediate Recovery Radar, AI search, and Admin moderation testing.
     */
    private static void seedDemoDataset(ItemService itemService, ClaimService claimService)
            throws InvalidInputException, StorageFullException, ItemNotFoundException, InvalidClaimException {
        String today = LocalDate.now().toString();
        String yesterday = LocalDate.now().minusDays(1).toString();
        String twoDaysAgo = LocalDate.now().minusDays(2).toString();

        // L1: Aisyah lost her black Casio scientific calculator at Main Library
        Item lostCalc = new Item(itemService.generateNextId(Item.TYPE_LOST), Item.TYPE_LOST, "A", "Calculator", yesterday, today);
        lostCalc.setName("Scientific calculator");
        lostCalc.setBrand("Casio");
        lostCalc.setDescription("Blue cat sticker on the back; initials A.R. scratched inside battery cover.");
        lostCalc.addColor("Black");
        lostCalc.addLocation("main-library");
        lostCalc.addTime("Morning");
        itemService.addItem(lostCalc);

        // F1: Wei Jie found a black Casio scientific calculator at Library entrance (same zone -> High match!)
        Item foundCalc = new Item(itemService.generateNextId(Item.TYPE_FOUND), Item.TYPE_FOUND, "B", "Calculator", today, today);
        foundCalc.setName("Scientific calculator");
        foundCalc.setBrand("Casio");
        foundCalc.setDescription("Blue cat sticker on the back. Initials A.R. scratched on the battery cover.");
        foundCalc.addColor("Black");
        foundCalc.addLocation("library-entrance");
        foundCalc.addTime("Afternoon");
        foundCalc.addAiSuggestedField("subCategory");
        foundCalc.addAiSuggestedField("colors");
        foundCalc.addAiSuggestedField("name");
        foundCalc.addAiSuggestedField("brand");
        foundCalc.addAiSuggestedField("description");
        itemService.addItem(foundCalc);

        // F2: Priya found a black water bottle at FSKTM (ready for "I lost my black bottle in MM5" AI search!)
        Item foundBlackBottle = new Item(itemService.generateNextId(Item.TYPE_FOUND), Item.TYPE_FOUND, "P", "Water bottle", today, today);
        foundBlackBottle.setName("Water bottle");
        foundBlackBottle.setBrand("Montigo");
        foundBlackBottle.setDescription("Matte black insulated flask left in MM5 lecture hall; small dent near base.");
        foundBlackBottle.addColor("Black");
        foundBlackBottle.addLocation("fsktm");
        foundBlackBottle.addTime("Morning");
        itemService.addItem(foundBlackBottle);

        // F3: Mei Ling found a blue Tupperware water bottle at DTC
        Item foundBlueBottle = new Item(itemService.generateNextId(Item.TYPE_FOUND), Item.TYPE_FOUND, "M", "Water bottle", yesterday, yesterday);
        foundBlueBottle.setName("Water bottle");
        foundBlueBottle.setBrand("Tupperware");
        foundBlueBottle.setDescription("Dent near the bottom. Name label partly peeled off.");
        foundBlueBottle.addColor("Blue");
        foundBlueBottle.addLocation("dtc");
        foundBlueBottle.addTime("Morning");
        itemService.addItem(foundBlueBottle);

        // F4: Hafiz found a black umbrella at Central bus stop
        Item foundUmbrella = new Item(itemService.generateNextId(Item.TYPE_FOUND), Item.TYPE_FOUND, "H", "Umbrella", twoDaysAgo, twoDaysAgo);
        foundUmbrella.setName("Long umbrella");
        foundUmbrella.setDescription("Wooden handle with a small crack.");
        foundUmbrella.addColor("Black");
        foundUmbrella.addLocation("central-bus");
        foundUmbrella.addTime("Evening");
        itemService.addItem(foundUmbrella);

        // F5: Priya found white Apple earphones at FSKTM
        Item foundEarphones = new Item(itemService.generateNextId(Item.TYPE_FOUND), Item.TYPE_FOUND, "P", "Earphones", yesterday, yesterday);
        foundEarphones.setName("Wireless earphones case");
        foundEarphones.setBrand("Apple");
        foundEarphones.setDescription("Scratch across the lid. Left earbud missing.");
        foundEarphones.addColor("White");
        foundEarphones.addLocation("fsktm");
        foundEarphones.addTime("Afternoon");
        itemService.addItem(foundEarphones);

        // L2: Daniel lost his blue Tupperware bottle at DTC / Student centre
        Item lostBlueBottle = new Item(itemService.generateNextId(Item.TYPE_LOST), Item.TYPE_LOST, "D", "Water bottle", yesterday, yesterday);
        lostBlueBottle.setBrand("Tupperware");
        lostBlueBottle.addColor("Blue");
        lostBlueBottle.addLocation("dtc");
        lostBlueBottle.addLocation("student-centre");
        lostBlueBottle.addTime("Morning");
        itemService.addItem(lostBlueBottle);

        // C1: Pending claim from Daniel on F3 (ready for Admin moderation queue)
        Claim pendingClaim = new Claim(
                claimService.generateNextId(),
                foundBlueBottle.getId(),
                lostBlueBottle.getId(),
                "D",
                false,
                "Blue Tupperware bottle with a small dent near the base and peeled label.",
                ""
        );
        pendingClaim.addMark("Scratch or damage");
        claimService.submitClaim(pendingClaim, itemService);
    }

    private static int resolvePort(String[] args) {
        int port = DEFAULT_PORT;
        String envPort = System.getenv("PORT");
        if (envPort != null && !envPort.trim().isEmpty()) {
            try {
                int parsed = Integer.parseInt(envPort.trim());
                if (parsed > 0 && parsed <= 65535) {
                    port = parsed;
                }
            } catch (NumberFormatException ignored) {
                // Fall back to default port
            }
        }
        if (args != null) {
            for (int i = 0; i < args.length; i++) {
                if (args[i] != null && args[i].startsWith("--port=")) {
                    try {
                        int parsed = Integer.parseInt(args[i].substring("--port=".length()).trim());
                        if (parsed > 0 && parsed <= 65535) {
                            port = parsed;
                        }
                    } catch (NumberFormatException ignored) {
                        System.err.println("[UM FindBack WARNING] Ignoring invalid --port argument: " + args[i]);
                    }
                }
            }
        }
        return port;
    }

    private static boolean hasFlag(String[] args, String flag) {
        if (args == null) {
            return false;
        }
        for (int i = 0; i < args.length; i++) {
            if (flag.equals(args[i])) {
                return true;
            }
        }
        return false;
    }
}
