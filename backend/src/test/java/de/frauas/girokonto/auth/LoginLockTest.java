package de.frauas.girokonto.auth;

import de.frauas.girokonto.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// §1: nach 5 Fehlversuchen 5 Minuten gesperrt (application.yml: max-failed-attempts 5, lock-minutes 5)
class LoginLockTest extends IntegrationTestBase {

    private static final String WRONG = "Falsch!Passwort9";

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void vierFehlversucheSperrenNochNicht() throws Exception {
        RegisteredUser anna = registerAndVerify();
        for (int i = 0; i < 4; i++) {
            login(anna.email(), WRONG).andExpect(status().isUnauthorized());
        }
        // 5. Versuch mit richtigem Passwort: nicht gesperrt → Code per Mail (428)
        login(anna.email(), PASSWORD).andExpect(status().isPreconditionRequired());
    }

    @Test
    void fuenfterFehlversuchSperrtAuchRichtigesPasswort() throws Exception {
        RegisteredUser anna = registerAndVerify();
        for (int i = 0; i < 4; i++) {
            login(anna.email(), WRONG).andExpect(status().isUnauthorized());
        }
        login(anna.email(), WRONG).andExpect(status().isLocked())
                .andExpect(jsonPath("$.message").value(containsString("5 Minuten")));

        login(anna.email(), PASSWORD).andExpect(status().isLocked());   // jetzt auch das richtige Passwort

        Instant lockedUntil = jdbc.queryForObject("SELECT locked_until FROM app_user WHERE id = ?", Timestamp.class,
                anna.userId()).toInstant();
        Duration rest = Duration.between(Instant.now(), lockedUntil);
        assertTrue(rest.compareTo(Duration.ofMinutes(4)) > 0 && rest.compareTo(Duration.ofMinutes(6)) < 0,
                "gesperrt für ca. 5 Minuten, war " + rest);
    }

    @Test
    void nachFuenfMinutenWiederMoeglich() throws Exception {
        RegisteredUser anna = registerAndVerify();
        for (int i = 0; i < 5; i++) {
            login(anna.email(), WRONG);
        }
        login(anna.email(), PASSWORD).andExpect(status().isLocked());

        // 5 Minuten "vergehen lassen": Sperre liegt jetzt in der Vergangenheit
        jdbc.update("UPDATE app_user SET locked_until = ? WHERE id = ?",
                Timestamp.from(Instant.now().minusSeconds(1)), anna.userId());

        login(anna.email(), PASSWORD).andExpect(status().isPreconditionRequired());   // Code kommt per Mail
        login(anna.email(), WRONG).andExpect(status().isUnauthorized());              // Zähler wieder bei 0
    }

    private ResultActions login(String email, String password) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", email, "password", password))));
    }
}
