package de.frauas.girokonto.sim;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Date;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

// Simulationszeit + Monatslauf (§8): "Monat vorspulen" stellt die Uhr auf denselben Tag im nächsten Monat
// und führt danach alle MonthlyJob-Beans nach order() aus. Jeder Job läuft je Simulationstag höchstens einmal
// (Tabelle job_run). Bricht ein Job ab, holt runDueJobs() beim nächsten Aufruf nur die fehlenden nach.
@Service
public class MonthlyRunService {

    private static final Logger log = LoggerFactory.getLogger(MonthlyRunService.class);
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

    public record SimState(LocalDate date, int offsetDays, List<String> jobsRun) {
    }

    private final SimClock clock;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final List<MonthlyJob> jobs;

    public MonthlyRunService(SimClock clock, JdbcTemplate jdbc, TransactionTemplate tx, List<MonthlyJob> jobs) {
        this.clock = clock;
        this.jdbc = jdbc;
        this.tx = tx;
        this.jobs = jobs.stream().sorted(Comparator.comparingInt(MonthlyJob::order)).toList();
    }

    // Beim Start: vorgespulte Tage aus der Datenbank übernehmen (erst jetzt, nach den Flyway-Migrationen)
    @EventListener(ApplicationReadyEvent.class)
    public void loadOffset() {
        Integer days = jdbc.queryForObject("SELECT offset_days FROM sim_clock WHERE id = 1", Integer.class);
        clock.setOffsetDays(days == null ? 0 : days);
    }

    public SimState state() {
        return new SimState(today(), clock.offsetDays(), List.of());
    }

    // Uhr einen Monat weiter, dann die Jobs für den neuen Tag
    public SimState advanceMonth() {
        LocalDate today = today();
        int days = (int) ChronoUnit.DAYS.between(today, today.plusMonths(1));
        Integer newOffset = tx.execute(s -> {
            jdbc.update("UPDATE sim_clock SET offset_days = offset_days + ? WHERE id = 1", days);
            return jdbc.queryForObject("SELECT offset_days FROM sim_clock WHERE id = 1", Integer.class);
        });
        clock.setOffsetDays(newOffset);
        log.info("Simulationszeit +{} Tage → {}", days, today());
        return runDueJobs();
    }

    // Alle Jobs für das aktuelle Simulationsdatum, die dort noch nicht gelaufen sind.
    // Jeder Job in eigener Transaktion: wirft einer, bleiben die vorherigen gespeichert.
    public SimState runDueJobs() {
        LocalDate runDate = today();
        YearMonth period = YearMonth.from(runDate);
        List<String> ran = new ArrayList<>();
        for (MonthlyJob job : jobs) {
            Integer done = jdbc.queryForObject("SELECT COUNT(*) FROM job_run WHERE run_date = ? AND job = ?",
                    Integer.class, Date.valueOf(runDate), job.name());
            if (done != null && done > 0) {
                continue;
            }
            tx.executeWithoutResult(s -> {
                job.run(period);
                jdbc.update("INSERT INTO job_run (run_date, job, finished_at) VALUES (?, ?, now())",
                        Date.valueOf(runDate), job.name());
            });
            ran.add(job.name());
            log.info("Monatslauf {}: {} fertig", period, job.name());
        }
        return new SimState(runDate, clock.offsetDays(), ran);
    }

    // in Reihenfolge, z. B. für die Admin-Anzeige
    public List<String> jobNames() {
        return jobs.stream().map(MonthlyJob::name).toList();
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(ZONE));
    }
}
