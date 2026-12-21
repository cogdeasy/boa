package com.bofa.corebanking.dao;

/** Builds bind values for {@code LIKE ? ESCAPE '!'} so that user text only ever matches literally. */
final class LikePatterns {

    static final String ESCAPE_CLAUSE = " ESCAPE '!'";

    private LikePatterns() {
    }

    static String escape(String text) {
        return text.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    static String prefix(String text) {
        return escape(text) + "%";
    }

    static String contains(String text) {
        return "%" + escape(text) + "%";
    }
}
