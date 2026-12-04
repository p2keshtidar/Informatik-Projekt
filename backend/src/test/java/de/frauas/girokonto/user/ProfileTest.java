package de.frauas.girokonto.user;

import com.fasterxml.jackson.databind.JsonNode;
import de.frauas.girokonto.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// §1 Profilverwaltung: GET/PUT /api/users/me, PUT /api/users/me/password, POST /api/auth/logout
class ProfileTest extends IntegrationTestBase {

    private static final String NEW_PASSWORD = "Neues!Gruen8Feld";

    private RegisteredUser anna;

    @BeforeEach
    void nutzer() throws Exception {
        anna = registerAndVerify();
    }

    // ---------------------------------------------------------------- Profil

    @Test
    void profilLesen() throws Exception {
        als(anna.accessToken(), get("/api/users/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(anna.userId()))
                .andExpect(jsonPath("$.email").value(anna.email()))
                .andExpect(jsonPath("$.firstName").value("Test"))
                .andExpect(jsonPath("$.lastName").value("Nutzer"))
                .andExpect(jsonPath("$.birthDate").value(BIRTH_DATE))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.phone").isString())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void profilAendern() throws Exception {
        als(anna.accessToken(), put("/api/users/me").contentType(MediaType.APPLICATION_JSON)
                .content(profil("  Anna ", "Apfelbaum", "0151 / 234-5678" + suffix(), "1999-05-17")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Anna"))          // Leerzeichen entfernt
                .andExpect(jsonPath("$.lastName").value("Apfelbaum"))
                .andExpect(jsonPath("$.phone").value("01512345678" + suffix()))   // normalisiert
                .andExpect(jsonPath("$.birthDate").value("1999-05-17"))
                .andExpect(jsonPath("$.email").value(anna.email()));      // E-Mail unverändert

        // bleibt gespeichert
        als(anna.accessToken(), get("/api/users/me"))
                .andExpect(jsonPath("$.lastName").value("Apfelbaum"));
    }

    @Test
    void eigeneTelefonnummerBehaltenIstOk() throws Exception {
        String phone = json.readTree(body(als(anna.accessToken(), get("/api/users/me")))).get("phone").asText();
        als(anna.accessToken(), put("/api/users/me").contentType(MediaType.APPLICATION_JSON)
                .content(profil("Anna", "Neu", phone, BIRTH_DATE)))
                .andExpect(status().isOk());
    }

    @Test
    void doppelteTelefonnummerGibt409() throws Exception {
        RegisteredUser ben = registerAndVerify();
        String bensPhone = json.readTree(body(als(ben.accessToken(), get("/api/users/me")))).get("phone").asText();

        als(anna.accessToken(), put("/api/users/me").contentType(MediaType.APPLICATION_JSON)
                .content(profil("Anna", "Nutzer", bensPhone, BIRTH_DATE)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Diese Telefonnummer wird schon verwendet"));
    }

    @Test
    void unter18Gibt400() throws Exception {
        String siebzehn = LocalDate.now().minusYears(17).toString();
        als(anna.accessToken(), put("/api/users/me").contentType(MediaType.APPLICATION_JSON)
                .content(profil("Anna", "Nutzer", newPhone(), siebzehn)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("18")));
    }

    @Test
    void leererNameGibt400() throws Exception {
        als(anna.accessToken(), put("/api/users/me").contentType(MediaType.APPLICATION_JSON)
                .content(profil(" ", "Nutzer", newPhone(), BIRTH_DATE)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void ohneTokenGibt401() throws Exception {
        mvc.perform(get("/api/users/me")).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- Passwort

    @Test
    void falschesAltesPasswortGibt400() throws Exception {
        als(anna.accessToken(), put("/api/users/me/password").contentType(MediaType.APPLICATION_JSON)
                .content(passwort("Falsch!Rot1Baum", NEW_PASSWORD)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Das aktuelle Passwort ist falsch"));
    }

    @Test
    void schwachesNeuesPasswortGibt400() throws Exception {
        als(anna.accessToken(), put("/api/users/me/password").contentType(MediaType.APPLICATION_JSON)
                .content(passwort(PASSWORD, "kurz")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void nachPasswortaenderungIstAlterTokenUngueltig() throws Exception {
        Tokens vorher = login(anna.email(), PASSWORD);

        String antwort = body(als(vorher.access(), put("/api/users/me/password").contentType(MediaType.APPLICATION_JSON)
                .content(passwort(PASSWORD, NEW_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isString())
                .andExpect(jsonPath("$.refreshToken").isString()));

        // alter Access-Token und alter Refresh-Token gehen nicht mehr
        als(vorher.access(), get("/api/users/me")).andExpect(status().isUnauthorized());
        als(anna.accessToken(), get("/api/users/me")).andExpect(status().isUnauthorized());
        refresh(vorher.refresh()).andExpect(status().isUnauthorized());

        // die neuen Tokens aus der Antwort gehen
        String neuerToken = json.readTree(antwort).get("accessToken").asText();
        als(neuerToken, get("/api/users/me")).andExpect(status().isOk());

        // Anmelden nur noch mit dem neuen Passwort
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", anna.email(), "password", PASSWORD))))
                .andExpect(status().isUnauthorized());
        login(anna.email(), NEW_PASSWORD);
    }

    // ---------------------------------------------------------------- Abmelden

    @Test
    void nachLogoutGehtRefreshNichtMehr() throws Exception {
        Tokens t = login(anna.email(), PASSWORD);

        mvc.perform(post("/api/auth/logout").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("refreshToken", t.refresh()))))
                .andExpect(status().isNoContent());

        refresh(t.refresh()).andExpect(status().isUnauthorized());
    }

    @Test
    void logoutMitUnbekanntemTokenGibtTrotzdem204() throws Exception {
        mvc.perform(post("/api/auth/logout").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"gibt-es-nicht\"}"))
                .andExpect(status().isNoContent());
    }

    @Test
    void logoutBeendetNurDiesesGeraet() throws Exception {
        Tokens handy = login(anna.email(), PASSWORD);
        Tokens laptop = login(anna.email(), PASSWORD);

        mvc.perform(post("/api/auth/logout").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("refreshToken", handy.refresh()))))
                .andExpect(status().isNoContent());

        refresh(handy.refresh()).andExpect(status().isUnauthorized());
        refresh(laptop.refresh()).andExpect(status().isOk());
    }

    // ---------------------------------------------------------------- Hilfsmethoden

    private record Tokens(String access, String refresh) {
    }

    // Anmelden in zwei Schritten wie in der App: Passwort → Code per Mail → mit Code
    private Tokens login(String email, String password) throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", email, "password", password))))
                .andExpect(status().isPreconditionRequired());
        String body = body(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", email, "password", password,
                                "code", lastCode(email)))))
                .andExpect(status().isOk()));
        JsonNode root = json.readTree(body);
        return new Tokens(root.get("accessToken").asText(), root.get("refreshToken").asText());
    }

    private ResultActions refresh(String refreshToken) throws Exception {
        return mvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("refreshToken", refreshToken))));
    }

    private ResultActions als(String token, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("Authorization", bearer(token)));
    }

    private static String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private String profil(String first, String last, String phone, String birthDate) throws Exception {
        return json.writeValueAsString(Map.of("firstName", first, "lastName", last, "phone", phone,
                "birthDate", birthDate));
    }

    private String passwort(String current, String neu) throws Exception {
        return json.writeValueAsString(Map.of("currentPassword", current, "newPassword", neu));
    }

    // je Testlauf eindeutige Endziffern, damit die Telefonnummer nicht mit alten Testdaten kollidiert
    private final String suffix = String.valueOf(System.nanoTime() % 1_000_000);

    private String suffix() {
        return suffix;
    }
}
