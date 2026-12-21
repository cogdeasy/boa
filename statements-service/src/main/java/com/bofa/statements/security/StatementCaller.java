package com.bofa.statements.security;

/** The signed-in caller as core-banking knows them: a customer with a CIF, or a staff user without one. */
public final class StatementCaller {

    private final String username;
    private final String cif;

    private StatementCaller(String username, String cif) {
        this.username = username;
        this.cif = cif;
    }

    public static StatementCaller customer(String username, String cif) {
        if (cif == null || cif.isEmpty()) {
            throw new IllegalArgumentException("A customer needs a CIF");
        }
        return new StatementCaller(username, cif);
    }

    public static StatementCaller staff(String username) {
        return new StatementCaller(username, null);
    }

    public String getUsername() {
        return username;
    }

    /** Null for staff. */
    public String getCif() {
        return cif;
    }

    public boolean isCustomer() {
        return cif != null;
    }

    @Override
    public String toString() {
        return username;
    }
}
