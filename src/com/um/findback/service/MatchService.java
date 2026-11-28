package com.um.findback.service;

import com.um.findback.exception.InvalidInputException;
import com.um.findback.exception.StorageFullException;
import com.um.findback.model.Item;
import com.um.findback.model.Match;
import com.um.findback.util.CampusCatalog;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Recovery Radar matching engine for UM FindBack.
 * Evaluates candidate Lost/Found item pairs using a weighted 5-factor scoring model
 * (category, colour, location, date, brand) with explainable factor reasons and manual sorting.
 */
public class MatchService {

    /** Minimum percentage score required for a candidate pair to appear in Recovery Radar. */
    public static final int MIN_MATCH_SCORE = 50;

    /**
     * Scores a single Lost/Found item pair across up to 5 explainable factors.
     * Returns {@code null} if the pair is ineligible (wrong types, inactive found item,
     * same owner, found before lost, or overall score below {@value #MIN_MATCH_SCORE}%).
     *
     * @param lostItem  Lost item report
     * @param foundItem Found item report
     * @return populated {@link Match} object if score {@code >= 50}, or {@code null} otherwise
     */
    public Match scorePair(Item lostItem, Item foundItem) {
        if (lostItem == null || foundItem == null) {
            return null;
        }
        if (!Item.TYPE_LOST.equals(lostItem.getReportType())
                || !Item.TYPE_FOUND.equals(foundItem.getReportType())) {
            return null;
        }
        if (!Item.STATUS_ACTIVE.equals(foundItem.getStatus())) {
            return null;
        }
        if (lostItem.getOwnerId().equals(foundItem.getOwnerId())) {
            return null;
        }

        LocalDate fd = LocalDate.parse(foundItem.getDateFrom());
        LocalDate lf = LocalDate.parse(lostItem.getDateFrom());
        LocalDate lt = LocalDate.parse(lostItem.getDateTo());
        if (fd.isBefore(lf)) {
            return null;
        }

        double pts = 0.0;
        double max = 0.0;
        String[] reasons = new String[Match.MAX_REASONS];
        int reasonCount = 0;

        // 1. Category (max 30)
        max += 30.0;
        String lostSub = lostItem.getSubCategory();
        String foundSub = foundItem.getSubCategory();
        String lostGroup = CampusCatalog.getGroupForSubCategory(lostSub);
        String foundGroup = CampusCatalog.getGroupForSubCategory(foundSub);

        if (lostSub.equalsIgnoreCase(foundSub)) {
            pts += 30.0;
            reasons[reasonCount++] = "Same category: " + foundSub;
        } else if (lostGroup != null && lostGroup.equalsIgnoreCase(foundGroup)) {
            pts += 15.0;
            reasons[reasonCount++] = "Similar category: " + foundSub + " (" + foundGroup + ")";
        } else {
            reasons[reasonCount++] = "Different category";
        }

        // 2. Colour (max 25, or 0/0 if colorNotSure or either report has no colors)
        if (!lostItem.isColorNotSure() && lostItem.getColorCount() > 0 && foundItem.getColorCount() > 0) {
            String[] lostColors = lostItem.getColors();
            String[] foundColors = foundItem.getColors();
            int intersection = 0;
            for (int i = 0; i < lostColors.length; i++) {
                for (int j = 0; j < foundColors.length; j++) {
                    if (lostColors[i].equalsIgnoreCase(foundColors[j])) {
                        intersection++;
                        break;
                    }
                }
            }
            int union = lostColors.length + foundColors.length - intersection;
            if (union > 0) {
                pts += 25.0 * intersection / union;
                max += 25.0;
                if (intersection == union) {
                    reasons[reasonCount++] = "Same colour (" + intersection + "/" + union + " matched)";
                } else if (intersection > 0) {
                    reasons[reasonCount++] = "Partial colour match (" + intersection + "/" + union + " matched)";
                } else {
                    reasons[reasonCount++] = "Different colour";
                }
            }
        }

        // 3. Location (max 20, or 0/0 if locationNotSure or either report has no locations)
        if (!lostItem.isLocationNotSure() && lostItem.getLocationCount() > 0 && foundItem.getLocationCount() > 0) {
            String[] lostLocs = lostItem.getLocations();
            int n = lostLocs.length;
            double dil = (n == 1) ? 1.0 : (n == 2) ? 0.85 : (n == 3) ? 0.75 : 0.6;

            String rawFoundLoc = foundItem.getLocations()[0];
            String resolvedFound = CampusCatalog.resolveLocationId(rawFoundLoc);
            String foundKey = (resolvedFound != null) ? resolvedFound : rawFoundLoc.trim();
            String foundLocName = CampusCatalog.getLocationName(foundKey);
            String foundZone = CampusCatalog.getZoneForLocation(foundKey);

            boolean samePlace = false;
            boolean sameZone = false;

            for (int i = 0; i < n; i++) {
                String resolvedLost = CampusCatalog.resolveLocationId(lostLocs[i]);
                String lostKey = (resolvedLost != null) ? resolvedLost : lostLocs[i].trim();
                if (lostKey.equalsIgnoreCase(foundKey)) {
                    samePlace = true;
                    break;
                }
                String lostZone = CampusCatalog.getZoneForLocation(lostKey);
                if (foundZone != null && foundZone.equalsIgnoreCase(lostZone)) {
                    sameZone = true;
                }
            }

            max += 20.0;
            if (samePlace) {
                pts += 20.0 * dil;
                reasons[reasonCount++] = "Same place: " + foundLocName;
            } else if (sameZone) {
                pts += 12.0 * dil;
                reasons[reasonCount++] = "Nearby: found at " + foundLocName;
            } else {
                reasons[reasonCount++] = "Different area: found at " + foundLocName;
            }
        }

        // 4. Date (max 15)
        max += 15.0;
        if (!fd.isAfter(lt)) {
            pts += 15.0;
            reasons[reasonCount++] = lf.equals(lt) ? "Found the same day" : "Found within your dates";
        } else {
            long daysAfter = ChronoUnit.DAYS.between(lt, fd);
            if (daysAfter <= 1) {
                pts += 10.0;
                reasons[reasonCount++] = "Found 1 day after your dates";
            } else if (daysAfter <= 3) {
                pts += 6.0;
                reasons[reasonCount++] = "Found " + daysAfter + " days after your dates";
            } else {
                reasons[reasonCount++] = "Found " + daysAfter + " days after your dates";
            }
        }

        // 5. Brand (max 10, or 0/0 if either brand is blank)
        String lostBrand = lostItem.getBrand();
        String foundBrand = foundItem.getBrand();
        if (!lostBrand.isEmpty() && !foundBrand.isEmpty()) {
            max += 10.0;
            if (lostBrand.equalsIgnoreCase(foundBrand)) {
                pts += 10.0;
                reasons[reasonCount++] = "Same brand: " + foundBrand;
            } else {
                reasons[reasonCount++] = "Different brand";
            }
        }

        int scorePercent = (max > 0.0) ? (int) Math.round((pts / max) * 100.0) : 0;
        if (scorePercent < MIN_MATCH_SCORE) {
            return null;
        }

        try {
            Match match = new Match(lostItem.getId(), foundItem.getId(), scorePercent);
            for (int i = 0; i < reasonCount; i++) {
                match.addReason(reasons[i]);
            }
            return match;
        } catch (InvalidInputException | StorageFullException e) {
            throw new IllegalStateException("Unexpected error while assembling Match object: " + e.getMessage(), e);
        }
    }

    /**
     * Scans all items in {@code itemService} to find candidate Found item matches for a Lost report.
     * Skips Found items that already have an APPROVED claim and optionally skips items hidden
     * by the Lost report owner ("Not mine"). Sorts matches descending by {@code scorePercent}
     * using manual Selection Sort.
     *
     * @param lostItem      target Lost item report
     * @param itemService   item repository service
     * @param claimService  claim service used to filter out items with an APPROVED claim
     * @param includeHidden {@code true} to include hidden matches, {@code false} to omit them
     * @return tightly sized, descending-sorted {@code Match[]}
     */
    public Match[] findMatchesForLostItem(
            Item lostItem,
            ItemService itemService,
            ClaimService claimService,
            boolean includeHidden
    ) {
        if (lostItem == null || itemService == null || !Item.TYPE_LOST.equals(lostItem.getReportType())) {
            return new Match[0];
        }

        Item[] allItems = itemService.getAllItems();
        Match[] buffer = new Match[allItems.length];
        int matchCount = 0;

        for (int i = 0; i < allItems.length; i++) {
            Item candidate = allItems[i];
            if (!Item.TYPE_FOUND.equals(candidate.getReportType())) {
                continue;
            }
            if (!Item.STATUS_ACTIVE.equals(candidate.getStatus())) {
                continue;
            }
            if (claimService != null && claimService.hasApprovedClaimForFound(candidate.getId())) {
                continue;
            }
            if (!includeHidden && lostItem.isMatchHidden(candidate.getId())) {
                continue;
            }
            Match scored = scorePair(lostItem, candidate);
            if (scored != null) {
                buffer[matchCount++] = scored;
            }
        }

        // Manual Selection Sort descending by scorePercent
        for (int i = 0; i < matchCount - 1; i++) {
            int maxIdx = i;
            for (int j = i + 1; j < matchCount; j++) {
                if (buffer[j].getScorePercent() > buffer[maxIdx].getScorePercent()) {
                    maxIdx = j;
                }
            }
            if (maxIdx != i) {
                Match temp = buffer[i];
                buffer[i] = buffer[maxIdx];
                buffer[maxIdx] = temp;
            }
        }

        Match[] result = new Match[matchCount];
        for (int i = 0; i < matchCount; i++) {
            result[i] = buffer[i];
        }
        return result;
    }
}
