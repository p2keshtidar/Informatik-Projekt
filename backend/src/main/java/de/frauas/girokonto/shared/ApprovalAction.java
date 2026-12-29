package de.frauas.girokonto.shared;

// Muss zu ck_approval_action passen (V3). Nur Modell A ab 2 Mitinhabern.
public enum ApprovalAction {
    CHANGE_MODEL,    // A → B
    ADD_MEMBER,      // neuen Mitinhaber einladen
    REMOVE_MEMBER,   // Mitinhaber entfernen
    LEAVE,           // selbst austreten (bleibt nur 1 übrig → Konto wird aufgelöst, 0 € nötig)
    CLOSE            // Konto auflösen (0 € nötig)
}
