package de.frauas.girokonto.sim;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicInteger;

// Simulationsuhr (§8): echte Zeit + sim_clock.offset_days.
// Alle Klassen, die sich die Clock-Bean holen (Buchungen, Codes, Tokens, Karten …), sehen damit die
// Simulationszeit. Den Offset setzt MonthlyRunService: beim Start aus der Datenbank und nach "Monat vorspulen".
public class SimClock extends Clock {

    private final Clock base;
    private final AtomicInteger offsetDays;

    public SimClock(Clock base) {
        this(base, new AtomicInteger());
    }

    private SimClock(Clock base, AtomicInteger offsetDays) {
        this.base = base;
        this.offsetDays = offsetDays;
    }

    @Override
    public Instant instant() {
        return base.instant().plus(Duration.ofDays(offsetDays.get()));
    }

    @Override
    public ZoneId getZone() {
        return base.getZone();
    }

    // gleicher Offset, andere Zeitzone (z. B. clock.withZone(Europe/Berlin) für "heute")
    @Override
    public Clock withZone(ZoneId zone) {
        return new SimClock(base.withZone(zone), offsetDays);
    }

    public int offsetDays() {
        return offsetDays.get();
    }

    void setOffsetDays(int days) {
        offsetDays.set(days);
    }
}
