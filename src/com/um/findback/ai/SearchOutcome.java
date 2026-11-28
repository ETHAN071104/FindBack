package com.um.findback.ai;

import com.um.findback.model.Item;

/**
 * Plain-array outcome object returned by natural-language Found item search,
 * bundling the extracted query attributes, matched public items, and a
 * human-readable explanation of how the query was interpreted.
 */
public class SearchOutcome {

    private final AIExtractionResult extraction;
    private final Item[] matchedItems;
    private final String explanation;

    /**
     * Constructs a new SearchOutcome with a defensive plain-array copy of matched items.
     *
     * @param extraction   structured attributes extracted from the user's query
     * @param matchedItems tightly sized plain array of matching Found items (may be null/empty)
     * @param explanation  human-readable interpretation summary
     */
    public SearchOutcome(AIExtractionResult extraction, Item[] matchedItems, String explanation) {
        this.extraction = extraction != null ? extraction : new AIExtractionResult();
        if (matchedItems == null) {
            this.matchedItems = new Item[0];
        } else {
            this.matchedItems = new Item[matchedItems.length];
            for (int i = 0; i < matchedItems.length; i++) {
                this.matchedItems[i] = matchedItems[i];
            }
        }
        this.explanation = explanation == null ? "" : explanation.trim();
    }

    /**
     * Returns the extracted query attributes.
     *
     * @return {@link AIExtractionResult}
     */
    public AIExtractionResult getExtraction() {
        return extraction;
    }

    /**
     * Returns a defensive plain-array copy of the matched public Found items.
     *
     * @return trimmed {@code Item[]}
     */
    public Item[] getMatchedItems() {
        Item[] copy = new Item[matchedItems.length];
        for (int i = 0; i < matchedItems.length; i++) {
            copy[i] = matchedItems[i];
        }
        return copy;
    }

    /**
     * Returns the number of matched Found items.
     *
     * @return matched item count
     */
    public int getMatchCount() {
        return matchedItems.length;
    }

    /**
     * Returns the human-readable summary explaining how the query was interpreted.
     *
     * @return explanation string
     */
    public String getExplanation() {
        return explanation;
    }

    @Override
    public String toString() {
        return "SearchOutcome{matchCount=" + matchedItems.length
                + ", usedFallback=" + extraction.isUsedFallback()
                + ", explanation='" + explanation + "'}";
    }
}
