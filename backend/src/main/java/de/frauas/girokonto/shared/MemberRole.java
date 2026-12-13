package de.frauas.girokonto.shared;

// Muss zu ck_account_member_role passen (V3).
// Modell A: alle CO_OWNER. Modell B: ADMIN (alles) oder RESTRICTED (nur bis Tageslimit ausgeben).
public enum MemberRole {
    CO_OWNER,
    ADMIN,
    RESTRICTED
}
