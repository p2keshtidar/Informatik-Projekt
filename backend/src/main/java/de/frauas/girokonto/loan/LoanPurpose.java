package de.frauas.girokonto.loan;

// Verwendungszweck – muss zu ck_loan_purpose passen (V1)
public enum LoanPurpose {
    CAR("Auto"),
    HOME("Wohnen"),
    OTHER("Sonstiges");

    private final String label;

    LoanPurpose(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
