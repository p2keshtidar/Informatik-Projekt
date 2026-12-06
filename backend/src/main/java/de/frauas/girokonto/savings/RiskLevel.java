package de.frauas.girokonto.savings;

// Risikostufe = welcher Teil jeder Rate in den Musterdepot-Fonds geht, der Rest bleibt Sparguthaben
public enum RiskLevel {
    CAUTIOUS(10),
    BALANCED(30),
    BOLD(60);

    private final int depotPercent;

    RiskLevel(int depotPercent) {
        this.depotPercent = depotPercent;
    }

    public int depotPercent() {
        return depotPercent;
    }

    // Depotanteil einer Rate in Cent (abgerundet), der Rest bleibt auf dem Sparkonto
    public long depotCents(long rateCents) {
        return rateCents * depotPercent / 100;
    }
}
