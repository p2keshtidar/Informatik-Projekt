package de.frauas.girokonto.sim;

import java.time.YearMonth;

// Ein Schritt im Monatslauf. Einfach als @Component implementieren – MonthlyRunService findet ihn.
// run() muss doppelt aufrufbar sein, ohne doppelt zu buchen (idempotencyKey mit Monat, z. B. "salary-5-2026-12").
public interface MonthlyJob {

    // eindeutig, wird in job_run gespeichert (höchstens 30 Zeichen), z. B. "SALARY"
    String name();

    // Reihenfolge: 10 Gehalt · 20 Sparraten · 30 Kreditraten · 40 Abos · 50 Fondskurse
    int order();

    void run(YearMonth period);
}
