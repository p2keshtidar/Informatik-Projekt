package de.frauas.girokonto.user;

import de.frauas.girokonto.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Locale;
import java.util.Map;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// §1 Profilverwaltung: E-Mail-Adresse ändern mit Code an die neue Adresse
// PUT /api/users/me/email · POST /api/users/me/email/confirm
class EmailChangeTest extends IntegrationTestBase {

    private RegisteredUser anna;
    private String neu;

    @BeforeEach
    void nutzer() throws Exception {
        anna = registerAndVerify();
        neu = newEmail();
    }

    @Test
    void codeGehtAnDieNeueAdresseUndAlteGiltNochBisZurBestaetigung() throws Exception {
        aendern(neu).andExpect(status().isAccepted());

        // Code-Mail ging an die neue Adresse
        lastCode(neu);
        // bis zur Bestätigung bleibt die alte Adresse
        als(get("/api/users/me")).andExpect(jsonPath("$.email").value(anna.email()));
    }

    @Test
    void nachBestaetigungGiltDieNeueAdresse() throws Exception {
        aendern(neu).andExpect(status().isAccepted());

        bestaetigen(lastCode(neu))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(neu));
        als(get("/api/users/me")).andExpect(jsonPath("$.email").value(neu));

        // Hinweis an die alte Adresse
        verify(mailService, atLeastOnce()).send(eq(anna.email()), contains("E-Mail-Adresse geändert"), anyString());
    }

    @Test
    void danachLoginNurMitNeuerAdresse() throws Exception {
        aendern(neu);
        bestaetigen(lastCode(neu)).andExpect(status().isOk());

        // alte Adresse kennt das System nicht mehr
        login(anna.email()).andExpect(status().isUnauthorized());

        // neue Adresse: Passwort → Code an die neue Adresse → angemeldet
        login(neu).andExpect(status().isPreconditionRequired());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", neu, "password", PASSWORD,
                                "code", lastCode(neu)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.email").value(neu));
    }

    @Test
    void falscherCodeGibt400UndAdresseBleibt() throws Exception {
        aendern(neu);
        String richtig = lastCode(neu);
        String falsch = richtig.equals("000000") ? "111111" : "000000";

        bestaetigen(falsch)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Der Code ist falsch oder abgelaufen"));
        als(get("/api/users/me")).andExpect(jsonPath("$.email").value(anna.email()));
    }

    @Test
    void vergebeneAdresseGibt409() throws Exception {
        RegisteredUser ben = registerAndVerify();

        aendern(ben.email())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Diese E-Mail-Adresse wird schon verwendet"));
        // auch mit Großbuchstaben
        aendern(ben.email().toUpperCase(Locale.ROOT)).andExpect(status().isConflict());
    }

    @Test
    void neueAdresseWirdKleinGeschrieben() throws Exception {
        aendern(neu.toUpperCase(Locale.ROOT)).andExpect(status().isAccepted());
        bestaetigen(lastCode(neu))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(neu));
    }

    @Test
    void gleicheAdresseGibt400() throws Exception {
        aendern(anna.email()).andExpect(status().isBadRequest());
    }

    @Test
    void ungueltigeAdresseGibt400() throws Exception {
        aendern("keine-adresse").andExpect(status().isBadRequest());
    }

    @Test
    void bestaetigenOhneAnfrageGibt400() throws Exception {
        bestaetigen("123456")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Es gibt keine offene Änderung der E-Mail-Adresse"));
    }

    @Test
    void ohneTokenGibt401() throws Exception {
        mvc.perform(put("/api/users/me/email").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", neu))))
                .andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- Hilfsmethoden

    private ResultActions aendern(String email) throws Exception {
        return als(put("/api/users/me/email").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", email))));
    }

    private ResultActions bestaetigen(String code) throws Exception {
        return als(post("/api/users/me/email/confirm").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("code", code))));
    }

    private ResultActions login(String email) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", email, "password", PASSWORD))));
    }

    private ResultActions als(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("Authorization", bearer(anna.accessToken())));
    }
}
