package com.um.findback.api;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import com.um.findback.ai.AIExtractionResult;
import com.um.findback.ai.SearchOutcome;
import com.um.findback.exception.AIServiceException;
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
import com.um.findback.util.JsonHelper;
import com.um.findback.util.JsonHelper.SimpleJsonObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Embedded pure-Java HTTP REST API and static asset server for UM FindBack,
 * powered by {@link com.sun.net.httpserver.HttpServer}.
 * Delegates all business rules strictly to Phase 2–4 services, persists immediately
 * after every mutating request, and maps every custom exception to structured JSON errors.
 */
public class ApiServer {

    private static final int MAX_QUERY_PARAMS = 16;

    private final int port;
    private final UserService userService;
    private final ItemService itemService;
    private final ClaimService claimService;
    private final MatchService matchService;
    private final AIService aiService;
    private final FileManager fileManager;
    private final ReportGenerator reportGenerator;
    private final String dataDir;
    private final Path webDirPath;
    private final String uploadDir;
    private final Path uploadDirPath;
    private final Object stateLock = new Object();

    private HttpServer server;

    /**
     * Constructs an ApiServer using default {@code "data"}, {@code "web"}, and {@code "uploads"} directories.
     *
     * @param port            TCP port to bind (e.g., {@code 8080})
     * @param userService     user storage service
     * @param itemService     item storage service
     * @param claimService    claim workflow service
     * @param matchService    Recovery Radar matching service
     * @param aiService       AI vision/search/upload service
     * @param fileManager     persistence manager
     * @param reportGenerator recovery report generator
     */
    public ApiServer(
            int port,
            UserService userService,
            ItemService itemService,
            ClaimService claimService,
            MatchService matchService,
            AIService aiService,
            FileManager fileManager,
            ReportGenerator reportGenerator
    ) {
        this(port, userService, itemService, claimService, matchService, aiService,
                fileManager, reportGenerator, FileManager.DEFAULT_DATA_DIR, "web", "uploads");
    }

    /**
     * Constructs an ApiServer with explicit directory paths.
     *
     * @param port            TCP port to bind
     * @param userService     user storage service
     * @param itemService     item storage service
     * @param claimService    claim workflow service
     * @param matchService    Recovery Radar matching service
     * @param aiService       AI vision/search/upload service
     * @param fileManager     persistence manager
     * @param reportGenerator recovery report generator
     * @param dataDir         persistence data directory path
     * @param webDir          static web directory path
     * @param uploadDir       uploaded image directory path
     */
    public ApiServer(
            int port,
            UserService userService,
            ItemService itemService,
            ClaimService claimService,
            MatchService matchService,
            AIService aiService,
            FileManager fileManager,
            ReportGenerator reportGenerator,
            String dataDir,
            String webDir,
            String uploadDir
    ) {
        this.port = port;
        this.userService = userService;
        this.itemService = itemService;
        this.claimService = claimService;
        this.matchService = matchService;
        this.aiService = aiService;
        this.fileManager = fileManager;
        this.reportGenerator = reportGenerator;
        this.dataDir = (dataDir == null || dataDir.trim().isEmpty()) ? FileManager.DEFAULT_DATA_DIR : dataDir.trim();
        this.webDirPath = Paths.get((webDir == null || webDir.trim().isEmpty()) ? "web" : webDir.trim()).toAbsolutePath().normalize();
        this.uploadDir = (uploadDir == null || uploadDir.trim().isEmpty()) ? "uploads" : uploadDir.trim();
        this.uploadDirPath = Paths.get(this.uploadDir).toAbsolutePath().normalize();
    }

    /**
     * Starts the embedded HTTP server and registers all static and REST API routes.
     *
     * @throws IOException if the port cannot be bound
     */
    public void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/", new RouterHandler());
        server.setExecutor(null);
        server.start();
    }

    /**
     * Stops the embedded HTTP server gracefully.
     */
    public void stop() {
        if (server != null) {
            server.stop(1);
            server = null;
        }
    }

    /**
     * Returns the configured TCP port.
     *
     * @return listening port
     */
    public int getPort() {
        return port;
    }

    private final class RouterHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            addCorsHeaders(exchange);
            String method = exchange.getRequestMethod().toUpperCase();
            if ("OPTIONS".equals(method)) {
                exchange.sendResponseHeaders(204, -1);
                exchange.close();
                return;
            }

            String path = exchange.getRequestURI().getPath();
            if (path == null || path.isEmpty()) {
                path = "/";
            }

            try {
                // Static routes
                if ("GET".equals(method) && ("/".equals(path) || "/index.html".equals(path))) {
                    serveIndexHtml(exchange);
                    return;
                }
                if ("GET".equals(method) && isWebStaticAsset(path)) {
                    serveWebStaticFile(exchange, path.substring(1));
                    return;
                }
                if ("GET".equals(method) && path.startsWith("/uploads/")) {
                    serveUploadFile(exchange, path.substring("/uploads/".length()));
                    return;
                }

                // REST API routes
                if ("GET".equals(method) && "/api/health".equals(path)) {
                    handleHealth(exchange);
                } else if ("GET".equals(method) && "/api/users".equals(path)) {
                    handleGetUsers(exchange);
                } else if ("GET".equals(method) && "/api/items".equals(path)) {
                    handleGetItems(exchange);
                } else if ("POST".equals(method) && "/api/items".equals(path)) {
                    handleCreateItem(exchange);
                } else if ("POST".equals(method) && "/api/items/update".equals(path)) {
                    handleUpdateItem(exchange);
                } else if ("POST".equals(method) && "/api/items/recover-self".equals(path)) {
                    handleRecoverSelf(exchange);
                } else if ("POST".equals(method) && "/api/items/delete".equals(path)) {
                    handleDeleteItem(exchange);
                } else if ("POST".equals(method) && "/api/items/takedown".equals(path)) {
                    handleTakeDownItem(exchange);
                } else if ("GET".equals(method) && "/api/matches".equals(path)) {
                    handleGetMatches(exchange);
                } else if ("POST".equals(method) && "/api/matches/hide".equals(path)) {
                    handleHideMatch(exchange);
                } else if ("POST".equals(method) && "/api/matches/restore".equals(path)) {
                    handleRestoreMatch(exchange);
                } else if ("GET".equals(method) && "/api/claims".equals(path)) {
                    handleGetClaims(exchange);
                } else if ("POST".equals(method) && "/api/claims".equals(path)) {
                    handleSubmitClaim(exchange);
                } else if ("POST".equals(method) && "/api/claims/approve".equals(path)) {
                    handleApproveClaim(exchange);
                } else if ("POST".equals(method) && "/api/claims/reject".equals(path)) {
                    handleRejectClaim(exchange);
                } else if ("POST".equals(method) && "/api/claims/propose".equals(path)) {
                    handleProposeMeeting(exchange);
                } else if ("POST".equals(method) && "/api/claims/accept".equals(path)) {
                    handleAcceptProposal(exchange);
                } else if ("POST".equals(method) && "/api/claims/complete".equals(path)) {
                    handleCompleteHandover(exchange);
                } else if ("POST".equals(method) && "/api/claims/thanks".equals(path)) {
                    handleSubmitThanks(exchange);
                } else if ("POST".equals(method) && "/api/ai/vision".equals(path)) {
                    handleAiVision(exchange);
                } else if ("POST".equals(method) && "/api/ai/search".equals(path)) {
                    handleAiSearch(exchange);
                } else if ("POST".equals(method) && "/api/reports/generate".equals(path)) {
                    handleGenerateReport(exchange);
                } else {
                    sendJson(exchange, 404, JsonHelper.errorToJson("Endpoint not found: " + method + " " + path, "NotFound"));
                }
            } catch (InvalidInputException e) {
                sendJson(exchange, 400, JsonHelper.errorToJson(e.getMessage(), "InvalidInputException"));
            } catch (ItemNotFoundException e) {
                sendJson(exchange, 404, JsonHelper.errorToJson(e.getMessage(), "ItemNotFoundException"));
            } catch (InvalidClaimException e) {
                sendJson(exchange, 409, JsonHelper.errorToJson(e.getMessage(), "InvalidClaimException"));
            } catch (StorageFullException e) {
                sendJson(exchange, 409, JsonHelper.errorToJson(e.getMessage(), "StorageFullException"));
            } catch (AIServiceException e) {
                String body = "{\"error\":" + JsonHelper.quote(e.getMessage())
                        + ",\"type\":\"AIServiceException\""
                        + ",\"fallbackHint\":\"AI analysis unavailable. Please enter item details manually.\"}";
                sendJson(exchange, 502, body);
            } catch (IOException e) {
                sendJson(exchange, 500, JsonHelper.errorToJson("Server I/O error: " + e.getMessage(), "IOException"));
            } catch (RuntimeException e) {
                sendJson(exchange, 500, JsonHelper.errorToJson("Internal server error: " + e.getMessage(), "InternalError"));
            }
        }
    }

    // -------------------------------------------------------------------------
    // Static Handlers
    // -------------------------------------------------------------------------

    private void serveIndexHtml(HttpExchange exchange) throws IOException {
        Path indexPath = webDirPath.resolve("index.html");
        if (Files.exists(indexPath) && Files.isRegularFile(indexPath)) {
            byte[] bytes = Files.readAllBytes(indexPath);
            sendBytes(exchange, 200, "text/html; charset=utf-8", bytes);
            return;
        }
        String statusHtml = "<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\">"
                + "<title>UM FindBack Backend API</title>"
                + "<style>body{font-family:system-ui,sans-serif;max-width:760px;margin:40px auto;padding:0 16px;line-height:1.5}"
                + "code{background:#f1ede8;padding:2px 6px;border-radius:4px}li{margin:6px 0}</style></head><body>"
                + "<h1>UM FindBack Pure-Java Backend</h1>"
                + "<p>Server is running on port <strong>" + port + "</strong>. Place your frontend prototype at <code>web/index.html</code> to serve the UI directly.</p>"
                + "<h2>Available Endpoints</h2><ul>"
                + "<li><code>GET /api/health</code></li>"
                + "<li><code>GET /api/users</code></li>"
                + "<li><code>GET /api/items</code> (supports <code>type</code>, <code>status</code>, <code>owner</code>, <code>publicOnly</code>, <code>q</code>, <code>cat</code>, <code>color</code>, <code>loc</code>, <code>days</code>)</li>"
                + "<li><code>POST /api/items</code>, <code>/api/items/update</code>, <code>/api/items/recover-self</code>, <code>/api/items/delete</code>, <code>/api/items/takedown</code></li>"
                + "<li><code>GET /api/matches?lostId=...</code>, <code>POST /api/matches/hide</code>, <code>POST /api/matches/restore</code></li>"
                + "<li><code>GET /api/claims</code>, <code>POST /api/claims</code>, <code>/api/claims/approve</code>, <code>/api/claims/reject</code>, <code>/api/claims/propose</code>, <code>/api/claims/accept</code>, <code>/api/claims/complete</code>, <code>/api/claims/thanks</code></li>"
                + "<li><code>POST /api/ai/vision</code>, <code>POST /api/ai/search</code></li>"
                + "<li><code>POST /api/reports/generate</code></li>"
                + "</ul></body></html>";
        sendBytes(exchange, 200, "text/html; charset=utf-8", statusHtml.getBytes(StandardCharsets.UTF_8));
    }

    private static boolean isWebStaticAsset(String path) {
        return "/manifest.webmanifest".equals(path)
                || "/sw.js".equals(path)
                || "/favicon.svg".equals(path)
                || "/icon-192.png".equals(path)
                || "/icon-512.png".equals(path)
                || "/apple-touch-icon.png".equals(path);
    }

    private void serveWebStaticFile(HttpExchange exchange, String fileName) throws IOException {
        Path resolved = webDirPath.resolve(fileName).normalize();
        if (!resolved.startsWith(webDirPath) || !Files.exists(resolved) || !Files.isRegularFile(resolved)) {
            sendJson(exchange, 404, JsonHelper.errorToJson("Static asset not found: " + fileName, "NotFound"));
            return;
        }
        String contentType = detectContentType(fileName);
        byte[] bytes = Files.readAllBytes(resolved);
        sendBytes(exchange, 200, contentType, bytes);
    }

    private void serveUploadFile(HttpExchange exchange, String rawFileName) throws IOException {
        if (rawFileName == null || rawFileName.isEmpty()
                || rawFileName.contains("..")
                || rawFileName.contains("/")
                || rawFileName.contains("\\")
                || rawFileName.indexOf('\0') != -1) {
            sendJson(exchange, 400, JsonHelper.errorToJson("Invalid upload filename.", "InvalidInputException"));
            return;
        }
        Path resolved = uploadDirPath.resolve(rawFileName).normalize();
        if (!resolved.startsWith(uploadDirPath) || !Files.exists(resolved) || !Files.isRegularFile(resolved)) {
            sendJson(exchange, 404, JsonHelper.errorToJson("Uploaded file not found: " + rawFileName, "ItemNotFoundException"));
            return;
        }
        String contentType = detectContentType(rawFileName);
        byte[] bytes = Files.readAllBytes(resolved);
        sendBytes(exchange, 200, contentType, bytes);
    }

    // -------------------------------------------------------------------------
    // REST API Handlers
    // -------------------------------------------------------------------------

    private void handleHealth(HttpExchange exchange) throws IOException {
        String json;
        synchronized (stateLock) {
            json = "{\"status\":\"ok\""
                    + ",\"userCount\":" + userService.getUserCount()
                    + ",\"itemCount\":" + itemService.getItemCount()
                    + ",\"claimCount\":" + claimService.getClaimCount() + "}";
        }
        sendJson(exchange, 200, json);
    }

    private void handleGetUsers(HttpExchange exchange) throws IOException {
        StringBuilder sb = new StringBuilder();
        synchronized (stateLock) {
            User[] users = userService.getAllUsers();
            sb.append('[');
            for (int i = 0; i < users.length; i++) {
                if (i > 0) {
                    sb.append(',');
                }
                sb.append(JsonHelper.userToJson(users[i]));
            }
            sb.append(']');
        }
        sendJson(exchange, 200, sb.toString());
    }

    private void handleGetItems(HttpExchange exchange) throws IOException, InvalidInputException {
        QueryParams qp = parseQueryParams(exchange.getRequestURI().getRawQuery());
        String type = qp.get("type", "");
        String status = qp.get("status", "");
        String owner = qp.get("owner", "");
        boolean publicOnly = "true".equalsIgnoreCase(qp.get("publicOnly", "false"));
        String keyword = qp.get("q", "");
        String cat = qp.get("cat", "");
        String colorParam = qp.get("color", "");
        String locParam = qp.get("loc", "");
        String daysParam = qp.get("days", "-1");

        StringBuilder sb = new StringBuilder();
        synchronized (stateLock) {
            if (publicOnly) {
                String[] colors = splitCommaNonEmpty(colorParam);
                String[] locs = splitCommaNonEmpty(locParam);
                int maxDays = parseIntStrict(daysParam, -1, "days");
                Item[] items = itemService.searchPublicFoundItems(
                        keyword, cat, colors, colors.length, locs, locs.length, maxDays, claimService);
                sb.append('[');
                for (int i = 0; i < items.length; i++) {
                    if (i > 0) {
                        sb.append(',');
                    }
                    sb.append(JsonHelper.itemToJson(items[i], true));
                }
                sb.append(']');
            } else {
                Item[] all = itemService.getAllItems();
                sb.append('[');
                int written = 0;
                for (int i = 0; i < all.length; i++) {
                    Item it = all[i];
                    if (!type.isEmpty() && !it.getReportType().equalsIgnoreCase(type)) {
                        continue;
                    }
                    if (!status.isEmpty() && !it.getStatus().equalsIgnoreCase(status)) {
                        continue;
                    }
                    if (!owner.isEmpty() && !it.getOwnerId().equals(owner)) {
                        continue;
                    }
                    if (written > 0) {
                        sb.append(',');
                    }
                    sb.append(JsonHelper.itemToJson(it, false));
                    written++;
                }
                sb.append(']');
            }
        }
        sendJson(exchange, 200, sb.toString());
    }

    private void handleCreateItem(HttpExchange exchange)
            throws IOException, InvalidInputException, StorageFullException {
        SimpleJsonObject body = JsonHelper.parseObject(readRequestBody(exchange));

        String reportType = body.getString("reportType", "");
        String ownerId = body.getString("ownerId", "");
        String subCategory = body.getString("subCategory", "");
        String name = body.getString("name", "");
        String brand = body.getString("brand", "");
        String description = body.getString("description", "");
        String dateFrom = body.getString("dateFrom", "");
        String dateTo = body.getString("dateTo", dateFrom);
        boolean colorNotSure = body.getBoolean("colorNotSure", false);
        boolean locationNotSure = body.getBoolean("locationNotSure", false);

        String[] colors = body.getStringArray("colors");
        String[] locations = body.getStringArray("locations");
        String[] times = body.getStringArray("times");
        String[] photoPaths = body.getStringArray("photoPaths");
        String[] photosBase64 = body.getStringArray("photosBase64");
        String[] aiFields = body.getStringArray("aiSuggestedFields");

        Item created;
        synchronized (stateLock) {
            String newId = itemService.generateNextId(reportType);
            created = new Item(
                    newId, reportType, ownerId, subCategory,
                    name, brand, description,
                    dateFrom, dateTo,
                    colorNotSure, locationNotSure,
                    System.currentTimeMillis()
            );

            for (int i = 0; i < colors.length; i++) {
                if (colors[i] != null && !colors[i].trim().isEmpty()) {
                    created.addColor(colors[i]);
                }
            }
            for (int i = 0; i < locations.length; i++) {
                if (locations[i] != null && !locations[i].trim().isEmpty()) {
                    String resolved = CampusCatalog.resolveLocationId(locations[i]);
                    created.addLocation(resolved != null ? resolved : locations[i].trim());
                }
            }
            for (int i = 0; i < times.length; i++) {
                if (times[i] != null && !times[i].trim().isEmpty()) {
                    created.addTime(times[i]);
                }
            }
            for (int i = 0; i < photoPaths.length; i++) {
                if (photoPaths[i] != null && !photoPaths[i].trim().isEmpty()) {
                    created.addPhotoPath(photoPaths[i]);
                }
            }
            for (int i = 0; i < photosBase64.length; i++) {
                if (photosBase64[i] != null && !photosBase64[i].trim().isEmpty()) {
                    String savedPath = aiService.saveUploadedImage(
                            photosBase64[i], newId + "_" + (created.getPhotoCount() + 1), uploadDir);
                    created.addPhotoPath(savedPath);
                }
            }
            for (int i = 0; i < aiFields.length; i++) {
                if (aiFields[i] != null && !aiFields[i].trim().isEmpty()) {
                    created.addAiSuggestedField(aiFields[i]);
                }
            }

            itemService.addItem(created);
            fileManager.saveAll(userService, itemService, claimService);
        }
        sendJson(exchange, 201, JsonHelper.itemToJson(created, false));
    }

    private void handleUpdateItem(HttpExchange exchange)
            throws IOException, InvalidInputException, ItemNotFoundException, InvalidClaimException, StorageFullException {
        SimpleJsonObject body = JsonHelper.parseObject(readRequestBody(exchange));

        String id = body.getString("id", body.getString("itemId", ""));
        String requesterId = body.getString("requesterId", "");
        String subCategory = body.hasKey("subCategory") ? body.getString("subCategory", null) : null;
        String name = body.hasKey("name") ? body.getString("name", "") : null;
        String brand = body.hasKey("brand") ? body.getString("brand", "") : null;
        String description = body.hasKey("description") ? body.getString("description", "") : null;
        String[] colors = body.hasKey("colors") ? body.getStringArray("colors") : null;
        int colorCount = colors != null ? colors.length : 0;
        String[] locations = body.hasKey("locations") ? body.getStringArray("locations") : null;
        int locationCount = locations != null ? locations.length : 0;
        if (locations != null) {
            for (int i = 0; i < locations.length; i++) {
                String resolved = CampusCatalog.resolveLocationId(locations[i]);
                if (resolved != null) {
                    locations[i] = resolved;
                }
            }
        }
        String dateFrom = body.hasKey("dateFrom") ? body.getString("dateFrom", null) : null;
        String dateTo = body.hasKey("dateTo") ? body.getString("dateTo", null) : null;
        String[] times = body.hasKey("times") ? body.getStringArray("times") : null;
        int timeCount = times != null ? times.length : 0;

        Item updated;
        synchronized (stateLock) {
            Item existing = itemService.findById(id);
            boolean colorNotSure = body.getBoolean("colorNotSure", existing.isColorNotSure());
            boolean locationNotSure = body.getBoolean("locationNotSure", existing.isLocationNotSure());

            updated = itemService.updateItem(
                    id, requesterId, subCategory, name, brand, description,
                    colors, colorCount, colorNotSure,
                    locations, locationCount, locationNotSure,
                    dateFrom, dateTo, times, timeCount,
                    claimService
            );
            fileManager.saveAll(userService, itemService, claimService);
        }
        sendJson(exchange, 200, JsonHelper.itemToJson(updated, false));
    }

    private void handleRecoverSelf(HttpExchange exchange)
            throws IOException, InvalidInputException, ItemNotFoundException, InvalidClaimException {
        SimpleJsonObject body = JsonHelper.parseObject(readRequestBody(exchange));
        String itemId = body.getString("itemId", body.getString("id", ""));
        String requesterId = body.getString("requesterId", "");

        Item updated;
        synchronized (stateLock) {
            itemService.markRecoveredBySelf(itemId, requesterId, claimService);
            updated = itemService.findById(itemId);
            fileManager.saveAll(userService, itemService, claimService);
        }
        sendJson(exchange, 200, JsonHelper.itemToJson(updated, false));
    }

    private void handleDeleteItem(HttpExchange exchange)
            throws IOException, InvalidInputException, ItemNotFoundException, InvalidClaimException {
        SimpleJsonObject body = JsonHelper.parseObject(readRequestBody(exchange));
        String itemId = body.getString("itemId", body.getString("id", ""));
        String requesterId = body.getString("requesterId", "");

        synchronized (stateLock) {
            itemService.deleteItem(itemId, requesterId, claimService);
            fileManager.saveAll(userService, itemService, claimService);
        }
        sendJson(exchange, 200, "{\"deleted\":true,\"itemId\":" + JsonHelper.quote(itemId) + "}");
    }

    private void handleTakeDownItem(HttpExchange exchange)
            throws IOException, InvalidInputException, ItemNotFoundException {
        SimpleJsonObject body = JsonHelper.parseObject(readRequestBody(exchange));
        String itemId = body.getString("itemId", body.getString("id", ""));
        String adminId = body.getString("adminId", "");
        String reason = body.getString("reason", "");

        Item updated;
        synchronized (stateLock) {
            User moderator = userService.findById(adminId);
            itemService.takeDownItem(itemId, moderator, reason, claimService);
            updated = itemService.findById(itemId);
            fileManager.saveAll(userService, itemService, claimService);
        }
        sendJson(exchange, 200, JsonHelper.itemToJson(updated, false));
    }

    private void handleGetMatches(HttpExchange exchange)
            throws IOException, InvalidInputException, ItemNotFoundException {
        QueryParams qp = parseQueryParams(exchange.getRequestURI().getRawQuery());
        String lostId = qp.get("lostId", "");
        if (lostId.trim().isEmpty()) {
            throw new InvalidInputException("Query parameter 'lostId' is required.");
        }
        boolean includeHidden = "true".equalsIgnoreCase(qp.get("includeHidden", "false"));

        StringBuilder sb = new StringBuilder();
        synchronized (stateLock) {
            Item lostItem = itemService.findById(lostId);
            Match[] matches = matchService.findMatchesForLostItem(lostItem, itemService, claimService, includeHidden);
            sb.append('[');
            for (int i = 0; i < matches.length; i++) {
                if (i > 0) {
                    sb.append(',');
                }
                Item foundItem = itemService.findById(matches[i].getFoundItemId());
                sb.append(JsonHelper.matchToJson(matches[i], foundItem));
            }
            sb.append(']');
        }
        sendJson(exchange, 200, sb.toString());
    }

    private void handleHideMatch(HttpExchange exchange)
            throws IOException, InvalidInputException, ItemNotFoundException, StorageFullException {
        SimpleJsonObject body = JsonHelper.parseObject(readRequestBody(exchange));
        String lostId = body.getString("lostId", "");
        String foundId = body.getString("foundId", "");

        Item lostItem;
        synchronized (stateLock) {
            lostItem = itemService.findById(lostId);
            lostItem.hideMatchId(foundId);
            fileManager.saveAll(userService, itemService, claimService);
        }
        sendJson(exchange, 200, JsonHelper.itemToJson(lostItem, false));
    }

    private void handleRestoreMatch(HttpExchange exchange)
            throws IOException, InvalidInputException, ItemNotFoundException {
        SimpleJsonObject body = JsonHelper.parseObject(readRequestBody(exchange));
        String lostId = body.getString("lostId", "");
        String foundId = body.getString("foundId", "");

        boolean restored;
        synchronized (stateLock) {
            Item lostItem = itemService.findById(lostId);
            restored = lostItem.restoreMatchId(foundId);
            fileManager.saveAll(userService, itemService, claimService);
        }
        sendJson(exchange, 200, "{\"restored\":" + restored
                + ",\"lostId\":" + JsonHelper.quote(lostId)
                + ",\"foundId\":" + JsonHelper.quote(foundId) + "}");
    }

    private void handleGetClaims(HttpExchange exchange) throws IOException {
        QueryParams qp = parseQueryParams(exchange.getRequestURI().getRawQuery());
        String status = qp.get("status", "");
        String claimant = qp.get("claimant", "");
        String foundId = qp.get("foundId", "");

        StringBuilder sb = new StringBuilder();
        synchronized (stateLock) {
            Claim[] base = !status.isEmpty()
                    ? claimService.getClaimsByStatus(status)
                    : claimService.getAllClaims();
            sb.append('[');
            int written = 0;
            for (int i = 0; i < base.length; i++) {
                Claim c = base[i];
                if (!claimant.isEmpty() && !c.getClaimantId().equals(claimant)) {
                    continue;
                }
                if (!foundId.isEmpty() && !c.getFoundId().equals(foundId)) {
                    continue;
                }
                if (written > 0) {
                    sb.append(',');
                }
                sb.append(JsonHelper.claimToJson(c));
                written++;
            }
            sb.append(']');
        }
        sendJson(exchange, 200, sb.toString());
    }

    private void handleSubmitClaim(HttpExchange exchange)
            throws IOException, InvalidInputException, ItemNotFoundException, InvalidClaimException, StorageFullException {
        SimpleJsonObject body = JsonHelper.parseObject(readRequestBody(exchange));

        String foundId = body.getString("foundId", "");
        String lostId = body.getString("lostId", "");
        String claimantId = body.getString("claimantId", "");
        boolean noMarks = body.getBoolean("noMarks", false);
        String evidenceText = body.getString("evidenceText", "");
        if (noMarks && evidenceText.trim().isEmpty()) {
            evidenceText = "No unique marks declared";
        }
        String proofPhotoPath = body.getString("proofPhotoPath", "");
        String proofPhotoBase64 = body.getString("proofPhotoBase64", "");
        String[] marks = body.getStringArray("marks");

        Claim created;
        synchronized (stateLock) {
            String newId = claimService.generateNextId();
            if (!proofPhotoBase64.trim().isEmpty()) {
                proofPhotoPath = aiService.saveUploadedImage(proofPhotoBase64, newId + "_proof", uploadDir);
            }
            created = new Claim(newId, foundId, lostId, claimantId, noMarks, evidenceText, proofPhotoPath);
            if (!noMarks) {
                for (int i = 0; i < marks.length; i++) {
                    if (marks[i] != null && !marks[i].trim().isEmpty()) {
                        created.addMark(marks[i]);
                    }
                }
            }
            claimService.submitClaim(created, itemService);
            fileManager.saveAll(userService, itemService, claimService);
        }
        sendJson(exchange, 201, JsonHelper.claimToJson(created));
    }

    private void handleApproveClaim(HttpExchange exchange)
            throws IOException, InvalidInputException, ItemNotFoundException, InvalidClaimException {
        SimpleJsonObject body = JsonHelper.parseObject(readRequestBody(exchange));
        String claimId = body.getString("claimId", "");
        String adminId = body.getString("adminId", "");

        Claim approved;
        synchronized (stateLock) {
            User moderator = userService.findById(adminId);
            approved = claimService.approveClaim(claimId, moderator);
            fileManager.saveAll(userService, itemService, claimService);
        }
        sendJson(exchange, 200, JsonHelper.claimToJson(approved));
    }

    private void handleRejectClaim(HttpExchange exchange)
            throws IOException, InvalidInputException, ItemNotFoundException, InvalidClaimException {
        SimpleJsonObject body = JsonHelper.parseObject(readRequestBody(exchange));
        String claimId = body.getString("claimId", "");
        String adminId = body.getString("adminId", "");
        String reason = body.getString("reason", "");
        String note = body.getString("note", "");

        Claim rejected;
        synchronized (stateLock) {
            User moderator = userService.findById(adminId);
            claimService.rejectClaim(claimId, moderator, reason, note);
            rejected = claimService.findById(claimId);
            fileManager.saveAll(userService, itemService, claimService);
        }
        sendJson(exchange, 200, JsonHelper.claimToJson(rejected));
    }

    private void handleProposeMeeting(HttpExchange exchange)
            throws IOException, InvalidInputException, ItemNotFoundException, InvalidClaimException {
        SimpleJsonObject body = JsonHelper.parseObject(readRequestBody(exchange));
        String claimId = body.getString("claimId", "");
        String userId = body.getString("userId", "");
        String location = body.getString("location", "");
        String date = body.getString("date", "");
        String time = body.getString("time", "");

        Claim updated;
        synchronized (stateLock) {
            claimService.proposeMeeting(claimId, userId, itemService, location, date, time);
            updated = claimService.findById(claimId);
            fileManager.saveAll(userService, itemService, claimService);
        }
        sendJson(exchange, 200, JsonHelper.claimToJson(updated));
    }

    private void handleAcceptProposal(HttpExchange exchange)
            throws IOException, InvalidInputException, ItemNotFoundException, InvalidClaimException {
        SimpleJsonObject body = JsonHelper.parseObject(readRequestBody(exchange));
        String claimId = body.getString("claimId", "");
        String userId = body.getString("userId", "");

        Claim updated;
        synchronized (stateLock) {
            claimService.acceptProposal(claimId, userId, itemService);
            updated = claimService.findById(claimId);
            fileManager.saveAll(userService, itemService, claimService);
        }
        sendJson(exchange, 200, JsonHelper.claimToJson(updated));
    }

    private void handleCompleteHandover(HttpExchange exchange)
            throws IOException, InvalidInputException, ItemNotFoundException, InvalidClaimException {
        SimpleJsonObject body = JsonHelper.parseObject(readRequestBody(exchange));
        String claimId = body.getString("claimId", "");
        String finderId = body.getString("finderId", "");
        String code = body.getString("code", "");

        Claim completed;
        synchronized (stateLock) {
            claimService.confirmHandover(claimId, finderId, code, itemService);
            completed = claimService.findById(claimId);
            fileManager.saveAll(userService, itemService, claimService);
        }
        sendJson(exchange, 200, JsonHelper.claimToJson(completed));
    }

    private void handleSubmitThanks(HttpExchange exchange)
            throws IOException, InvalidInputException, ItemNotFoundException, InvalidClaimException {
        SimpleJsonObject body = JsonHelper.parseObject(readRequestBody(exchange));
        String claimId = body.getString("claimId", "");
        String ownerId = body.getString("ownerId", "");
        String message = body.getString("message", "");

        Claim updated;
        synchronized (stateLock) {
            claimService.submitThanks(claimId, ownerId, message);
            updated = claimService.findById(claimId);
            fileManager.saveAll(userService, itemService, claimService);
        }
        sendJson(exchange, 200, JsonHelper.claimToJson(updated));
    }

    private void handleAiVision(HttpExchange exchange)
            throws IOException, InvalidInputException, AIServiceException {
        SimpleJsonObject body = JsonHelper.parseObject(readRequestBody(exchange));
        String imageBase64 = body.getString("imageBase64", body.getString("base64", ""));
        String mimeType = body.getString("mimeType", "image/jpeg");
        if (imageBase64.trim().isEmpty()) {
            throw new InvalidInputException("Field 'imageBase64' is required.");
        }

        AIExtractionResult result = aiService.analyzeItemPhotoBase64(imageBase64, mimeType);
        sendJson(exchange, 200, JsonHelper.extractionToJson(result));
    }

    private void handleAiSearch(HttpExchange exchange) throws IOException, InvalidInputException {
        SimpleJsonObject body = JsonHelper.parseObject(readRequestBody(exchange));
        String query = body.getString("query", "");

        SearchOutcome outcome;
        synchronized (stateLock) {
            outcome = aiService.naturalLanguageSearch(query, itemService, claimService);
        }

        Item[] matched = outcome.getMatchedItems();
        StringBuilder sb = new StringBuilder();
        sb.append('{');
        sb.append("\"extraction\":").append(JsonHelper.extractionToJson(outcome.getExtraction())).append(',');
        sb.append("\"explanation\":").append(JsonHelper.quote(outcome.getExplanation())).append(',');
        sb.append("\"usedFallback\":").append(outcome.getExtraction().isUsedFallback()).append(',');
        sb.append("\"items\":[");
        for (int i = 0; i < matched.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(JsonHelper.itemToJson(matched[i], true));
        }
        sb.append("]}");
        sendJson(exchange, 200, sb.toString());
    }

    private void handleGenerateReport(HttpExchange exchange) throws IOException {
        String reportText;
        synchronized (stateLock) {
            reportText = reportGenerator.generateAndSaveReport(itemService, claimService, dataDir);
        }
        String filePath = dataDir + "/" + ReportGenerator.REPORT_FILE_NAME;
        String json = "{\"report\":" + JsonHelper.quote(reportText)
                + ",\"file\":" + JsonHelper.quote(filePath) + "}";
        sendJson(exchange, 200, json);
    }

    // -------------------------------------------------------------------------
    // HTTP & Query Parsing Utilities (Plain Arrays Only)
    // -------------------------------------------------------------------------

    private static void addCorsHeaders(HttpExchange exchange) {
        Headers headers = exchange.getResponseHeaders();
        headers.set("Access-Control-Allow-Origin", "*");
        headers.set("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS");
        headers.set("Access-Control-Allow-Headers", "Content-Type");
    }

    private static void sendJson(HttpExchange exchange, int statusCode, String jsonBody) throws IOException {
        byte[] bytes = jsonBody.getBytes(StandardCharsets.UTF_8);
        sendBytes(exchange, statusCode, "application/json; charset=utf-8", bytes);
    }

    private static void sendBytes(HttpExchange exchange, int statusCode, String contentType, byte[] bytes)
            throws IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
            out.flush();
        }
    }

    private static String readRequestBody(HttpExchange exchange) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (InputStream in = exchange.getRequestBody()) {
            byte[] buf = new byte[4096];
            int read;
            while ((read = in.read(buf)) != -1) {
                baos.write(buf, 0, read);
            }
        }
        return baos.toString(StandardCharsets.UTF_8);
    }

    private static String detectContentType(String fileName) {
        String lower = fileName.toLowerCase();
        if (lower.endsWith(".png")) {
            return "image/png";
        }
        if (lower.endsWith(".svg")) {
            return "image/svg+xml; charset=utf-8";
        }
        if (lower.endsWith(".webmanifest")) {
            return "application/manifest+json; charset=utf-8";
        }
        if (lower.endsWith(".js")) {
            return "application/javascript; charset=utf-8";
        }
        if (lower.endsWith(".webp")) {
            return "image/webp";
        }
        if (lower.endsWith(".gif")) {
            return "image/gif";
        }
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
            return "image/jpeg";
        }
        return "application/octet-stream";
    }

    private static String[] splitCommaNonEmpty(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return new String[0];
        }
        String[] parts = FileManager.splitByDelimiter(raw, ',');
        String[] buf = new String[parts.length];
        int count = 0;
        for (int i = 0; i < parts.length; i++) {
            String trimmed = parts[i].trim();
            if (!trimmed.isEmpty()) {
                buf[count++] = trimmed;
            }
        }
        String[] result = new String[count];
        for (int i = 0; i < count; i++) {
            result[i] = buf[i];
        }
        return result;
    }

    private static int parseIntStrict(String raw, int defaultVal, String fieldName) throws InvalidInputException {
        if (raw == null || raw.trim().isEmpty()) {
            return defaultVal;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            throw new InvalidInputException("Invalid integer for '" + fieldName + "': '" + raw + "'.", e);
        }
    }

    private static QueryParams parseQueryParams(String rawQuery) {
        QueryParams qp = new QueryParams();
        if (rawQuery == null || rawQuery.isEmpty()) {
            return qp;
        }
        String[] pairs = FileManager.splitByDelimiter(rawQuery, '&');
        for (int i = 0; i < pairs.length; i++) {
            String pair = pairs[i];
            if (pair.isEmpty()) {
                continue;
            }
            int eq = pair.indexOf('=');
            String k = (eq == -1) ? pair : pair.substring(0, eq);
            String v = (eq == -1) ? "" : pair.substring(eq + 1);
            String decodedKey = URLDecoder.decode(k, StandardCharsets.UTF_8);
            String decodedVal = URLDecoder.decode(v, StandardCharsets.UTF_8);
            qp.put(decodedKey, decodedVal);
        }
        return qp;
    }

    private static final class QueryParams {
        private final String[] keys = new String[MAX_QUERY_PARAMS];
        private final String[] values = new String[MAX_QUERY_PARAMS];
        private int count = 0;

        void put(String key, String value) {
            for (int i = 0; i < count; i++) {
                if (keys[i].equals(key)) {
                    values[i] = value;
                    return;
                }
            }
            if (count < MAX_QUERY_PARAMS) {
                keys[count] = key;
                values[count] = value;
                count++;
            }
        }

        String get(String key, String defaultVal) {
            for (int i = 0; i < count; i++) {
                if (keys[i].equals(key)) {
                    return values[i];
                }
            }
            return defaultVal;
        }
    }
}
