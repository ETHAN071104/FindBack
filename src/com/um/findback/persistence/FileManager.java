package com.um.findback.persistence;

import com.um.findback.exception.InvalidInputException;
import com.um.findback.exception.StorageFullException;
import com.um.findback.model.Admin;
import com.um.findback.model.Claim;
import com.um.findback.model.Item;
import com.um.findback.model.Student;
import com.um.findback.model.User;
import com.um.findback.service.ClaimService;
import com.um.findback.service.ItemService;
import com.um.findback.service.UserService;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

/**
 * Pure-Java UTF-8 text-file persistence manager for UM FindBack.
 * Handles atomic saves (write to {@code .tmp}, flush/close, then atomic replace) and
 * resilient restart recovery across {@code students.txt}, {@code admins.txt},
 * {@code items.txt}, and {@code claims.txt} using plain arrays and manual character parsing.
 */
public class FileManager {

    /** Default directory used when no directory path is specified. */
    public static final String DEFAULT_DATA_DIR = "data";

    private static final String STUDENTS_FILE = "students.txt";
    private static final String ADMINS_FILE = "admins.txt";
    private static final String ITEMS_FILE = "items.txt";
    private static final String CLAIMS_FILE = "claims.txt";

    private static final int STUDENT_COLUMNS = 3;
    private static final int ADMIN_COLUMNS = 2;
    private static final int ITEM_COLUMNS = 20;
    private static final int CLAIM_COLUMNS = 23;

    private final Path dataDirPath;

    /**
     * Constructs a FileManager using the default {@code "data"} directory.
     *
     * @throws IOException if the data directory cannot be created
     */
    public FileManager() throws IOException {
        this(DEFAULT_DATA_DIR);
    }

    /**
     * Constructs a FileManager targeting the specified data directory,
     * creating the directory (and any missing parent directories) if needed.
     *
     * @param dataDir path to the persistence directory (defaults to {@code "data"} if null/blank)
     * @throws IOException if the directory cannot be created
     */
    public FileManager(String dataDir) throws IOException {
        String effectiveDir = (dataDir == null || dataDir.trim().isEmpty()) ? DEFAULT_DATA_DIR : dataDir.trim();
        this.dataDirPath = Paths.get(effectiveDir);
        Files.createDirectories(this.dataDirPath);
    }

    /**
     * Returns the resolved persistence directory path.
     *
     * @return {@link Path} of the managed data directory
     */
    public Path getDataDirPath() {
        return dataDirPath;
    }

    /**
     * Atomically saves all users, items, and claims to their respective UTF-8 text files.
     *
     * @param userService  user service to persist
     * @param itemService  item service to persist
     * @param claimService claim service to persist
     * @throws IOException if any file write or atomic move fails
     */
    public void saveAll(UserService userService, ItemService itemService, ClaimService claimService)
            throws IOException {
        saveUsers(userService);
        saveItems(itemService);
        saveClaims(claimService);
    }

    /**
     * Atomically saves all {@link Student} records to {@code students.txt} and
     * all {@link Admin} records to {@code admins.txt}.
     *
     * @param userService user service whose accounts will be persisted
     * @throws IOException if writing or replacing either file fails
     */
    public void saveUsers(UserService userService) throws IOException {
        if (userService == null) {
            return;
        }
        User[] allUsers = userService.getAllUsers();
        String[] studentLines = new String[allUsers.length];
        int studentCount = 0;
        String[] adminLines = new String[allUsers.length];
        int adminCount = 0;

        for (int i = 0; i < allUsers.length; i++) {
            User user = allUsers[i];
            if (user instanceof Student) {
                studentLines[studentCount++] = user.toFileRecord();
            } else if (user instanceof Admin) {
                adminLines[adminCount++] = user.toFileRecord();
            }
        }

        writeLinesAtomically(dataDirPath.resolve(STUDENTS_FILE), studentLines, studentCount);
        writeLinesAtomically(dataDirPath.resolve(ADMINS_FILE), adminLines, adminCount);
    }

    /**
     * Atomically saves all {@link Item} reports to {@code items.txt}.
     *
     * @param itemService item service whose reports will be persisted
     * @throws IOException if writing or replacing {@code items.txt} fails
     */
    public void saveItems(ItemService itemService) throws IOException {
        if (itemService == null) {
            return;
        }
        Item[] allItems = itemService.getAllItems();
        String[] lines = new String[allItems.length];
        for (int i = 0; i < allItems.length; i++) {
            lines[i] = allItems[i].toFileRecord();
        }
        writeLinesAtomically(dataDirPath.resolve(ITEMS_FILE), lines, allItems.length);
    }

    /**
     * Atomically saves all {@link Claim} records to {@code claims.txt}.
     *
     * @param claimService claim service whose records will be persisted
     * @throws IOException if writing or replacing {@code claims.txt} fails
     */
    public void saveClaims(ClaimService claimService) throws IOException {
        if (claimService == null) {
            return;
        }
        Claim[] allClaims = claimService.getAllClaims();
        String[] lines = new String[allClaims.length];
        for (int i = 0; i < allClaims.length; i++) {
            lines[i] = allClaims[i].toFileRecord();
        }
        writeLinesAtomically(dataDirPath.resolve(CLAIMS_FILE), lines, allClaims.length);
    }

    /**
     * Loads persisted state into the provided services.
     * On first run (when neither {@code students.txt} nor {@code admins.txt} exists),
     * seeds the default UM accounts and immediately persists them to disk.
     * Malformed lines are logged to {@link System#err} and skipped without aborting recovery.
     *
     * @param userService  target user service
     * @param itemService  target item service
     * @param claimService target claim service
     * @throws IOException if an I/O error occurs while reading files or saving seeded users
     */
    public void loadAll(UserService userService, ItemService itemService, ClaimService claimService)
            throws IOException {
        Files.createDirectories(dataDirPath);

        if (userService != null) {
            Path studentsPath = dataDirPath.resolve(STUDENTS_FILE);
            Path adminsPath = dataDirPath.resolve(ADMINS_FILE);
            if (!Files.exists(studentsPath) && !Files.exists(adminsPath)) {
                try {
                    userService.seedDefaultUsers();
                } catch (StorageFullException | InvalidInputException e) {
                    System.err.println("[FileManager WARNING] Failed while seeding default users: " + e.getMessage());
                }
                saveUsers(userService);
            } else {
                if (Files.exists(studentsPath)) {
                    loadStudents(studentsPath, userService);
                }
                if (Files.exists(adminsPath)) {
                    loadAdmins(adminsPath, userService);
                }
            }
        }

        if (itemService != null) {
            Path itemsPath = dataDirPath.resolve(ITEMS_FILE);
            if (Files.exists(itemsPath)) {
                loadItems(itemsPath, itemService);
            }
        }

        if (claimService != null) {
            Path claimsPath = dataDirPath.resolve(CLAIMS_FILE);
            if (Files.exists(claimsPath)) {
                loadClaims(claimsPath, claimService);
            }
        }
    }

    private void loadStudents(Path filePath, UserService userService) throws IOException {
        try (BufferedReader reader = openUtf8Reader(filePath)) {
            String line;
            int lineNum = 0;
            while ((line = reader.readLine()) != null) {
                lineNum++;
                if (line.trim().isEmpty()) {
                    continue;
                }
                try {
                    String[] cols = splitByDelimiter(line, '|');
                    if (cols.length != STUDENT_COLUMNS) {
                        logWarning(STUDENTS_FILE, lineNum, "Expected " + STUDENT_COLUMNS + " columns, found " + cols.length);
                        continue;
                    }
                    String userId = User.desanitize(cols[0]);
                    String name = User.desanitize(cols[1]);
                    String email = User.desanitize(cols[2]);
                    Student student = new Student(userId, name, email);
                    userService.addUser(student);
                } catch (InvalidInputException | StorageFullException e) {
                    logWarning(STUDENTS_FILE, lineNum, e.getMessage());
                }
            }
        }
    }

    private void loadAdmins(Path filePath, UserService userService) throws IOException {
        try (BufferedReader reader = openUtf8Reader(filePath)) {
            String line;
            int lineNum = 0;
            while ((line = reader.readLine()) != null) {
                lineNum++;
                if (line.trim().isEmpty()) {
                    continue;
                }
                try {
                    String[] cols = splitByDelimiter(line, '|');
                    if (cols.length != ADMIN_COLUMNS) {
                        logWarning(ADMINS_FILE, lineNum, "Expected " + ADMIN_COLUMNS + " columns, found " + cols.length);
                        continue;
                    }
                    String userId = User.desanitize(cols[0]);
                    String name = User.desanitize(cols[1]);
                    Admin admin = new Admin(userId, name);
                    userService.addUser(admin);
                } catch (InvalidInputException | StorageFullException e) {
                    logWarning(ADMINS_FILE, lineNum, e.getMessage());
                }
            }
        }
    }

    private void loadItems(Path filePath, ItemService itemService) throws IOException {
        try (BufferedReader reader = openUtf8Reader(filePath)) {
            String line;
            int lineNum = 0;
            while ((line = reader.readLine()) != null) {
                lineNum++;
                if (line.trim().isEmpty()) {
                    continue;
                }
                try {
                    String[] cols = splitByDelimiter(line, '|');
                    if (cols.length != ITEM_COLUMNS) {
                        logWarning(ITEMS_FILE, lineNum, "Expected " + ITEM_COLUMNS + " columns, found " + cols.length);
                        continue;
                    }

                    String id = User.desanitize(cols[0]);
                    String reportType = User.desanitize(cols[1]);
                    String ownerId = User.desanitize(cols[2]);
                    String subCategory = User.desanitize(cols[3]);
                    String[] colors = parseSubArray(cols[4]);
                    boolean colorNotSure = parseBooleanStrict(cols[5], "colorNotSure");
                    String name = User.desanitize(cols[6]);
                    String brand = User.desanitize(cols[7]);
                    String description = User.desanitize(cols[8]);
                    String[] locations = parseSubArray(cols[9]);
                    boolean locationNotSure = parseBooleanStrict(cols[10], "locationNotSure");
                    String dateFrom = User.desanitize(cols[11]);
                    String dateTo = User.desanitize(cols[12]);
                    String[] times = parseSubArray(cols[13]);
                    String[] photoPaths = parseSubArray(cols[14]);
                    String[] aiSuggestedFields = parseSubArray(cols[15]);
                    String[] hiddenMatchIds = parseSubArray(cols[16]);
                    String status = User.desanitize(cols[17]);
                    String removedReason = User.desanitize(cols[18]);
                    long createdAt = parseLongStrict(cols[19], "createdAt");

                    Item item = new Item(
                            id, reportType, ownerId, subCategory,
                            name, brand, description,
                            dateFrom, dateTo,
                            colorNotSure, locationNotSure, createdAt
                    );

                    for (int i = 0; i < colors.length; i++) {
                        item.addColor(colors[i]);
                    }
                    for (int i = 0; i < locations.length; i++) {
                        item.addLocation(locations[i]);
                    }
                    for (int i = 0; i < times.length; i++) {
                        item.addTime(times[i]);
                    }
                    for (int i = 0; i < photoPaths.length; i++) {
                        item.addPhotoPath(photoPaths[i]);
                    }
                    for (int i = 0; i < aiSuggestedFields.length; i++) {
                        item.addAiSuggestedField(aiSuggestedFields[i]);
                    }
                    for (int i = 0; i < hiddenMatchIds.length; i++) {
                        item.hideMatchId(hiddenMatchIds[i]);
                    }

                    String normalizedStatus = status.trim().toUpperCase();
                    if (Item.STATUS_RECOVERED.equals(normalizedStatus)) {
                        item.markRecovered();
                    } else if (Item.STATUS_REMOVED.equals(normalizedStatus)) {
                        String effectiveReason = removedReason.trim().isEmpty() ? "Removed" : removedReason;
                        item.markRemoved(effectiveReason);
                    } else if (!Item.STATUS_ACTIVE.equals(normalizedStatus)) {
                        throw new InvalidInputException("Unknown item status: '" + status + "'.");
                    }

                    itemService.addItem(item);
                } catch (InvalidInputException | StorageFullException e) {
                    logWarning(ITEMS_FILE, lineNum, e.getMessage());
                }
            }
        }
    }

    private void loadClaims(Path filePath, ClaimService claimService) throws IOException {
        try (BufferedReader reader = openUtf8Reader(filePath)) {
            String line;
            int lineNum = 0;
            while ((line = reader.readLine()) != null) {
                lineNum++;
                if (line.trim().isEmpty()) {
                    continue;
                }
                try {
                    String[] cols = splitByDelimiter(line, '|');
                    if (cols.length != CLAIM_COLUMNS) {
                        logWarning(CLAIMS_FILE, lineNum, "Expected " + CLAIM_COLUMNS + " columns, found " + cols.length);
                        continue;
                    }

                    String id = User.desanitize(cols[0]);
                    String foundId = User.desanitize(cols[1]);
                    String lostId = User.desanitize(cols[2]);
                    String claimantId = User.desanitize(cols[3]);
                    String[] marks = parseSubArray(cols[4]);
                    boolean noMarks = parseBooleanStrict(cols[5], "noMarks");
                    String evidenceText = User.desanitize(cols[6]);
                    String proofPhotoPath = User.desanitize(cols[7]);
                    String status = User.desanitize(cols[8]);
                    String rejectReason = User.desanitize(cols[9]);
                    String rejectNote = User.desanitize(cols[10]);
                    String handoverCode = User.desanitize(cols[11]);
                    String proposalLocation = User.desanitize(cols[12]);
                    String proposalDate = User.desanitize(cols[13]);
                    String proposalTime = User.desanitize(cols[14]);
                    String proposalBy = User.desanitize(cols[15]);
                    boolean proposalConfirmed = parseBooleanStrict(cols[16], "proposalConfirmed");
                    String collectedLocation = User.desanitize(cols[17]);
                    String thanksMessage = User.desanitize(cols[18]);
                    long createdAt = parseLongStrict(cols[19], "createdAt");
                    long approvedAt = parseLongStrict(cols[20], "approvedAt");
                    long completedAt = parseLongStrict(cols[21], "completedAt");
                    long lastActivityAt = parseLongStrict(cols[22], "lastActivityAt");

                    Claim claim = new Claim(
                            id, foundId, lostId, claimantId,
                            noMarks, evidenceText, proofPhotoPath, createdAt
                    );

                    for (int i = 0; i < marks.length; i++) {
                        claim.addMark(marks[i]);
                    }

                    claim.restorePersistedState(
                            status, rejectReason, rejectNote, handoverCode,
                            proposalLocation, proposalDate, proposalTime, proposalBy,
                            proposalConfirmed, collectedLocation, thanksMessage,
                            approvedAt, completedAt, lastActivityAt
                    );

                    claimService.addClaim(claim);
                } catch (InvalidInputException | StorageFullException e) {
                    logWarning(CLAIMS_FILE, lineNum, e.getMessage());
                }
            }
        }
    }

    /**
     * Manually splits a string on a single character delimiter while preserving all empty
     * leading, interior, and trailing fields (without regex quirks).
     *
     * @param line      input line to split
     * @param delimiter single separator character (e.g., {@code '|'} or {@code ','})
     * @return plain {@code String[]} of fields (length 0 if {@code line} is null)
     */
    public static String[] splitByDelimiter(String line, char delimiter) {
        if (line == null) {
            return new String[0];
        }
        int delimiterCount = 0;
        int len = line.length();
        for (int i = 0; i < len; i++) {
            if (line.charAt(i) == delimiter) {
                delimiterCount++;
            }
        }

        String[] parts = new String[delimiterCount + 1];
        int partIndex = 0;
        int start = 0;
        for (int i = 0; i < len; i++) {
            if (line.charAt(i) == delimiter) {
                parts[partIndex++] = line.substring(start, i);
                start = i + 1;
            }
        }
        parts[partIndex] = line.substring(start);
        return parts;
    }

    /**
     * Parses a comma-separated sub-array field produced by {@link User#joinArray(String[], int)},
     * restoring escaped {@code <COMMA>}, {@code <PIPE>}, and {@code \n} sequences.
     *
     * @param encoded serialized comma-separated sub-array field
     * @return plain {@code String[]} of restored non-empty elements
     */
    public static String[] parseSubArray(String encoded) {
        if (encoded == null || encoded.isEmpty()) {
            return new String[0];
        }
        String[] raw = splitByDelimiter(encoded, ',');
        String[] result = new String[raw.length];
        for (int i = 0; i < raw.length; i++) {
            String unescapedComma = raw[i].replace("<COMMA>", ",");
            result[i] = User.desanitize(unescapedComma);
        }
        return result;
    }

    private void writeLinesAtomically(Path targetFile, String[] lines, int lineCount) throws IOException {
        Files.createDirectories(dataDirPath);
        Path tmpFile = targetFile.resolveSibling(targetFile.getFileName().toString() + ".tmp");
        try (BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(tmpFile.toFile()), StandardCharsets.UTF_8))) {
            for (int i = 0; i < lineCount; i++) {
                writer.write(lines[i]);
                writer.newLine();
            }
            writer.flush();
        }
        Files.move(tmpFile, targetFile, StandardCopyOption.REPLACE_EXISTING);
    }

    private static BufferedReader openUtf8Reader(Path filePath) throws IOException {
        return new BufferedReader(
                new InputStreamReader(new FileInputStream(filePath.toFile()), StandardCharsets.UTF_8));
    }

    private static boolean parseBooleanStrict(String value, String fieldName) throws InvalidInputException {
        if (value == null) {
            throw new InvalidInputException("Missing boolean value for '" + fieldName + "'.");
        }
        String trimmed = value.trim();
        if ("true".equalsIgnoreCase(trimmed)) {
            return true;
        }
        if ("false".equalsIgnoreCase(trimmed)) {
            return false;
        }
        throw new InvalidInputException("Invalid boolean value for '" + fieldName + "': '" + trimmed + "'.");
    }

    private static long parseLongStrict(String value, String fieldName) throws InvalidInputException {
        if (value == null || value.trim().isEmpty()) {
            throw new InvalidInputException("Missing numeric value for '" + fieldName + "'.");
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            throw new InvalidInputException("Invalid long value for '" + fieldName + "': '" + value + "'.", e);
        }
    }

    private static void logWarning(String fileName, int lineNumber, String reason) {
        System.err.println("[FileManager WARNING] Skipping malformed record in "
                + fileName + " (line " + lineNumber + "): " + reason);
    }
}
