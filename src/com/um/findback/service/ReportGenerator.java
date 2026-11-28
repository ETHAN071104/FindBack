package com.um.findback.service;

import com.um.findback.model.Claim;
import com.um.findback.model.Item;
import com.um.findback.persistence.FileManager;

import java.io.BufferedWriter;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;

/**
 * Generates administrative campus recovery statistics for UM FindBack,
 * appends pipe-delimited summary snapshots to {@code recovery_reports.txt},
 * and returns a formatted human-readable report for CLI or UI display.
 */
public class ReportGenerator {

    /** Output file name for appended pipe-delimited recovery report snapshots. */
    public static final String REPORT_FILE_NAME = "recovery_reports.txt";

    /**
     * Computes live campus recovery metrics using plain loops, appends a UTF-8 pipe-delimited
     * summary row to {@code <dataDir>/recovery_reports.txt}, and returns a formatted report string.
     *
     * <p>Persisted row format:
     * {@code dateIso|totalLost|totalFound|activeFound|pendingClaims|handoversInProgress|recoveredThisMonth|totalRecovered|rejectedClaims|removedReports}
     *
     * @param itemService  item service providing all Lost and Found reports
     * @param claimService claim service providing all ownership claims
     * @param dataDir      target data directory (defaults to {@code "data"} if null or blank)
     * @return formatted multi-line human-readable recovery summary
     * @throws IOException if creating the directory or appending to {@code recovery_reports.txt} fails
     */
    public String generateAndSaveReport(ItemService itemService, ClaimService claimService, String dataDir)
            throws IOException {
        int totalLost = 0;
        int totalFound = 0;
        int activeFound = 0;
        int removedReports = 0;

        if (itemService != null) {
            Item[] items = itemService.getAllItems();
            for (int i = 0; i < items.length; i++) {
                Item item = items[i];
                if (Item.TYPE_LOST.equals(item.getReportType())) {
                    totalLost++;
                } else if (Item.TYPE_FOUND.equals(item.getReportType())) {
                    totalFound++;
                    if (Item.STATUS_ACTIVE.equals(item.getStatus())) {
                        activeFound++;
                    }
                }
                if (Item.STATUS_REMOVED.equals(item.getStatus())) {
                    removedReports++;
                }
            }
        }

        int pendingClaims = 0;
        int handoversInProgress = 0;
        int recoveredThisMonth = 0;
        int totalRecovered = 0;
        int rejectedClaims = 0;

        YearMonth currentMonth = YearMonth.now();
        ZoneId systemZone = ZoneId.systemDefault();

        if (claimService != null) {
            Claim[] claims = claimService.getAllClaims();
            for (int i = 0; i < claims.length; i++) {
                Claim claim = claims[i];
                String status = claim.getStatus();
                if (Claim.STATUS_PENDING.equals(status)) {
                    pendingClaims++;
                } else if (Claim.STATUS_APPROVED.equals(status)) {
                    handoversInProgress++;
                } else if (Claim.STATUS_COMPLETED.equals(status)) {
                    totalRecovered++;
                    if (claim.getCompletedAt() > 0L) {
                        YearMonth completedMonth = YearMonth.from(
                                Instant.ofEpochMilli(claim.getCompletedAt()).atZone(systemZone));
                        if (completedMonth.equals(currentMonth)) {
                            recoveredThisMonth++;
                        }
                    }
                } else if (Claim.STATUS_REJECTED.equals(status)) {
                    rejectedClaims++;
                }
            }
        }

        String dateIso = LocalDate.now().toString();
        String recordLine = dateIso + "|" + totalLost + "|" + totalFound + "|" + activeFound
                + "|" + pendingClaims + "|" + handoversInProgress
                + "|" + recoveredThisMonth + "|" + totalRecovered
                + "|" + rejectedClaims + "|" + removedReports;

        String effectiveDir = (dataDir == null || dataDir.trim().isEmpty())
                ? FileManager.DEFAULT_DATA_DIR
                : dataDir.trim();
        Path dirPath = Paths.get(effectiveDir);
        Files.createDirectories(dirPath);
        Path reportPath = dirPath.resolve(REPORT_FILE_NAME);

        try (BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(reportPath.toFile(), true), StandardCharsets.UTF_8))) {
            writer.write(recordLine);
            writer.newLine();
            writer.flush();
        }

        StringBuilder summary = new StringBuilder();
        summary.append("==================================================\n");
        summary.append("  UM FindBack - Campus Recovery Summary Report\n");
        summary.append("==================================================\n");
        summary.append("Report Date            : ").append(dateIso).append('\n');
        summary.append("Total Lost Reports     : ").append(totalLost).append('\n');
        summary.append("Total Found Reports    : ").append(totalFound).append('\n');
        summary.append("Active Found Items     : ").append(activeFound).append('\n');
        summary.append("Claims Pending Review  : ").append(pendingClaims).append('\n');
        summary.append("Handovers In Progress  : ").append(handoversInProgress).append('\n');
        summary.append("Recovered This Month   : ").append(recoveredThisMonth).append('\n');
        summary.append("Total Recovered (All)  : ").append(totalRecovered).append('\n');
        summary.append("Rejected Claims        : ").append(rejectedClaims).append('\n');
        summary.append("Removed Reports        : ").append(removedReports).append('\n');
        summary.append("--------------------------------------------------\n");
        summary.append("Saved To               : ").append(reportPath.toString()).append('\n');
        summary.append("File Record            : ").append(recordLine);
        return summary.toString();
    }
}
