package de.frauas.girokonto.common;

import de.frauas.girokonto.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Jeder Fehler hat dasselbe Format mit Zeitstempel (echte Uhrzeit), damit man ihn im Log wiederfindet
class ErrorFormatTest extends IntegrationTestBase {

    @Test
    void validierungsfehler400() throws Exception {
        pruefe(mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest()), "/api/auth/register");
    }

    @Test
    void ohneToken401() throws Exception {
        pruefe(mvc.perform(get("/api/accounts")).andExpect(status().isUnauthorized()), "/api/accounts");
    }

    @Test
    void fremdesKonto403() throws Exception {
        RegisteredUser anna = registerAndVerify();
        RegisteredUser ben = registerAndVerify();
        String path = "/api/accounts/" + mainAccountId(ben.userId()) + "/bookings";
        pruefe(mvc.perform(get(path).header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isForbidden()), path);
    }

    @Test
    void unbekannt404() throws Exception {
        RegisteredUser anna = registerAndVerify();
        pruefe(mvc.perform(get("/api/gibt-es-nicht").header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isNotFound()), "/api/gibt-es-nicht");
    }

    private void pruefe(ResultActions result, String path) throws Exception {
        result.andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.message").exists())
                .andExpect(jsonPath("$.path").value(path));
        String ts = json.readTree(result.andReturn().getResponse().getContentAsString()).get("timestamp").asText();
        // echte Zeit, nicht die (evtl. vorgespulte) Simulationsuhr
        assertTrue(Duration.between(Instant.parse(ts), Instant.now()).abs().toMinutes() < 1, ts);
    }
}
