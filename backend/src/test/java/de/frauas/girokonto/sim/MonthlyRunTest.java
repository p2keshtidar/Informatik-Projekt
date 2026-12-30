package de.frauas.girokonto.sim;

import com.fasterxml.jackson.databind.JsonNode;
import de.frauas.girokonto.IntegrationTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// §3.1 Gehalt · §8 Simulationszeit + Monatslauf (Admin) · Benachrichtigungen
@Import(MonthlyRunTest.TestJobs.class)
class MonthlyRunTest extends IntegrationTestBase {

    private static final String ADMIN_EMAIL = "admin@phd-kontor.de";
    private static final String ADMIN_PASSWORD = "Admin!Kontor2026";
    private static final long START = 1_000_000L;
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

    // zwei Test-Jobs um das Gehalt herum (order 5 und 15), um die Reihenfolge zu prüfen
    @TestConfiguration
    static class TestJobs {
        @Bean
        MonthlyJob firstJob() {
            return job("TEST_FIRST", 5);
        }

        @Bean
        MonthlyJob lastJob() {
            return job("TEST_LAST", 15);
        }

        private static MonthlyJob job(String name, int order) {
            return new MonthlyJob() {
                public String name() { return name; }
                public int order() { return order; }
                public void run(YearMonth period) { }
            };
        }
    }

    @Autowired
    private MonthlyRunService monthlyRun;

    @Autowired
    private SalaryJob salaryJob;

    @Autowired
    private JdbcTemplate jdbc;

    // Uhr zurück auf heute, damit andere Tests nicht in der Zukunft laufen
    @AfterEach
    void uhrZuruecksetzen() {
        jdbc.update("UPDATE sim_clock SET offset_days = 0 WHERE id = 1");
        jdbc.update("DELETE FROM job_run");
        // Kurse aus dem Monatslauf wieder weg, damit die Sparplan-Tests feste Kurse haben
        jdbc.update("DELETE FROM fund_price WHERE period <> (SELECT MIN(period) FROM fund_price)");
        monthlyRun.loadOffset();
    }

    // ---------------------------------------------------------------- Admin

    @Test
    void normalerNutzerBekommt403() throws Exception {
        RegisteredUser anna = registerAndVerify();
        mvc.perform(get("/api/admin/sim").header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/sim/advance-month").header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isForbidden());
        assertEquals(0, offset());
    }

    @Test
    void adminSpultEinenMonatVor() throws Exception {
        String admin = adminToken();
        LocalDate heute = LocalDate.now(ZONE);

        mvc.perform(get("/api/admin/sim").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value(heute.toString()))
                .andExpect(jsonPath("$.offsetDays").value(0));

        mvc.perform(post("/api/admin/sim/advance-month").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value(heute.plusMonths(1).toString()))
                .andExpect(jsonPath("$.jobsRun[0]").value("TEST_FIRST"))
                .andExpect(jsonPath("$.jobsRun[1]").value("SALARY"))
                .andExpect(jsonPath("$.jobsRun[2]").value("TEST_LAST"));

        assertTrue(offset() >= 28);
        // Der Admin-Token gilt weiter (Anmeldung läuft in echter Zeit)
        mvc.perform(get("/api/admin/sim").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value(heute.plusMonths(1).toString()));
    }

    @Test
    void jobsLaufenInDerRichtigenReihenfolge() {
        assertEquals(List.of("TEST_FIRST", "SALARY", "TEST_LAST", "SAVINGS_RATE", "LOAN_RATE", "SUBSCRIPTION", "FUND_PRICE",
                "STATEMENT"), monthlyRun.jobNames());
    }

    @Test
    void schonGelaufeneJobsLaufenNichtNochmal() {
        List<String> erste = monthlyRun.runDueJobs().jobsRun();
        List<String> zweite = monthlyRun.runDueJobs().jobsRun();
        assertEquals(8, erste.size());
        assertEquals(List.of(), zweite);
    }

    // ---------------------------------------------------------------- Gehalt

    @Test
    void gehaltKommtGenauEinmalAn() throws Exception {
        RegisteredUser anna = registerAndVerify();
        Long konto = mainAccountId(anna.userId());
        mvc.perform(put("/api/users/me/salary").header("Authorization", bearer(anna.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"monthlySalaryCents\":250000}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.monthlySalaryCents").value(250000));

        mvc.perform(post("/api/admin/sim/advance-month").header("Authorization", bearer(adminToken())))
                .andExpect(status().isOk());
        assertEquals(START + 250_000, accountRepository.balanceOf(konto));

        // derselbe Monat noch einmal (z. B. Job nachgeholt) → keine zweite Buchung
        YearMonth monat = YearMonth.from(LocalDate.now(ZONE).plusMonths(1));
        salaryJob.run(monat);
        salaryJob.run(monat);
        assertEquals(START + 250_000, accountRepository.balanceOf(konto));

        assertEquals(1, jdbc.queryForObject("""
                SELECT COUNT(*) FROM booking b JOIN booking_line bl ON bl.booking_id = b.id
                 WHERE b.type = 'SALARY' AND bl.account_id = ? AND bl.category = 'Einnahmen'""",
                Integer.class, konto));
    }

    @Test
    void gehaltNullGibtKeineBuchung() throws Exception {
        RegisteredUser anna = registerAndVerify();
        Long konto = mainAccountId(anna.userId());

        salaryJob.run(YearMonth.now());

        assertEquals(START, accountRepository.balanceOf(konto));
    }

    @Test
    void gehaltAusserhalbDerGrenzenGibt400() throws Exception {
        RegisteredUser anna = registerAndVerify();
        for (String wert : List.of("-1", "1000001")) {
            mvc.perform(put("/api/users/me/salary").header("Authorization", bearer(anna.accessToken()))
                            .contentType(MediaType.APPLICATION_JSON).content("{\"monthlySalaryCents\":" + wert + "}"))
                    .andExpect(status().isBadRequest());
        }
    }

    // ---------------------------------------------------------------- Benachrichtigungen

    @Test
    void benachrichtigungLesenUndAlsGelesenMarkieren() throws Exception {
        RegisteredUser anna = registerAndVerify();
        RegisteredUser ben = registerAndVerify();
        jdbc.update("UPDATE app_user SET monthly_salary_cents = 100000 WHERE id = ?", anna.userId());
        salaryJob.run(YearMonth.now());
        salaryJob.run(YearMonth.now());   // zweimal → trotzdem nur 1 Nachricht

        mvc.perform(get("/api/notifications/unread-count").header("Authorization", bearer(anna.accessToken())))
                .andExpect(jsonPath("$.count").value(1));
        String liste = body(mvc.perform(get("/api/notifications").header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].type").value("SALARY"))
                .andExpect(jsonPath("$[0].title").value("Gehalt eingegangen"))
                .andExpect(jsonPath("$[0].read").value(false))
                .andExpect(jsonPath("$[1]").doesNotExist()));
        long id = json.readTree(liste).get(0).get("id").asLong();

        // fremde Nachricht → 404
        mvc.perform(post("/api/notifications/{id}/read", id).header("Authorization", bearer(ben.accessToken())))
                .andExpect(status().isNotFound());

        mvc.perform(post("/api/notifications/{id}/read", id).header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true));
        mvc.perform(get("/api/notifications/unread-count").header("Authorization", bearer(anna.accessToken())))
                .andExpect(jsonPath("$.count").value(0));
    }

    // ---------------------------------------------------------------- Hilfsmethoden

    // Demo-Admin aus V5 anmelden: Passwort → Code per Mail → Token
    private String adminToken() throws Exception {
        Map<String, String> creds = Map.of("email", ADMIN_EMAIL, "password", ADMIN_PASSWORD);
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(creds)))
                .andExpect(status().isPreconditionRequired());
        String body = body(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", ADMIN_EMAIL, "password", ADMIN_PASSWORD,
                                "code", lastCode(ADMIN_EMAIL)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.role").value("ADMIN")));
        JsonNode root = json.readTree(body);
        return root.get("accessToken").asText();
    }

    private int offset() {
        return jdbc.queryForObject("SELECT offset_days FROM sim_clock WHERE id = 1", Integer.class);
    }

    private static String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }
}
