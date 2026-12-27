package de.frauas.girokonto.contact;

import de.frauas.girokonto.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// §2 Adressbuch: anlegen über E-Mail/IBAN/Telefon, doppelt 409, sich selbst 400, löschen, beim Überweisen speichern
class ContactTest extends IntegrationTestBase {

    @Test
    void anlegenListeLoeschen() throws Exception {
        RegisteredUser anna = registerAndVerify();
        RegisteredUser ben = registerAndVerify();

        long id = json.readTree(add(anna, ben.email(), "Benni").andExpect(status().isCreated())
                .andExpect(jsonPath("$.nickname").value("Benni"))
                .andExpect(jsonPath("$.maskedIban").value(org.hamcrest.Matchers.containsString(" **** ")))
                .andReturn().getResponse().getContentAsString()).get("id").asLong();

        list(anna).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].iban").isNotEmpty());
        list(ben).andExpect(jsonPath("$.length()").value(0));   // Adressbuch ist pro Nutzer

        mvc.perform(delete("/api/contacts/{id}", id).header("Authorization", bearer(ben.accessToken())))
                .andExpect(status().isNotFound());               // fremder Eintrag
        mvc.perform(delete("/api/contacts/{id}", id).header("Authorization", bearer(anna.accessToken())))
                .andExpect(status().isNoContent());
        list(anna).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void doppeltSelbstUnbekannt() throws Exception {
        RegisteredUser anna = registerAndVerify();
        RegisteredUser ben = registerAndVerify();
        String benIban = json.readTree(add(anna, ben.email(), null).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("iban").asText();

        add(anna, benIban, "nochmal").andExpect(status().isConflict())    // gleiche Person über IBAN
                .andExpect(jsonPath("$.message").value(ContactService.DUPLICATE));
        add(anna, anna.email(), null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(ContactService.SELF));
        add(anna, "niemand@test.de", null).andExpect(status().isNotFound());
    }

    @Test
    void ueberweisungMitSaveContactSpeichertEmpfaenger() throws Exception {
        RegisteredUser anna = registerAndVerify();
        RegisteredUser ben = registerAndVerify();
        transfer(anna, ben, "t1", true);
        transfer(anna, ben, "t2", true);    // zweites Mal: kein Fehler, kein zweiter Eintrag
        list(anna).andExpect(jsonPath("$.length()").value(1));

        RegisteredUser carl = registerAndVerify();
        transfer(anna, carl, "t3", false);
        list(anna).andExpect(jsonPath("$.length()").value(1));
    }

    private void transfer(RegisteredUser from, RegisteredUser to, String key, boolean save) throws Exception {
        mvc.perform(post("/api/transfers").header("Authorization", bearer(from.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recipient\":\"" + to.email() + "\",\"amountCents\":100,\"purpose\":\"Test\","
                                + "\"idempotencyKey\":\"" + key + "\",\"saveContact\":" + save + "}"))
                .andExpect(status().isOk());
    }

    private ResultActions list(RegisteredUser user) throws Exception {
        return mvc.perform(get("/api/contacts").header("Authorization", bearer(user.accessToken())))
                .andExpect(status().isOk());
    }

    private ResultActions add(RegisteredUser user, String recipient, String nickname) throws Exception {
        String nick = nickname == null ? "" : ",\"nickname\":\"" + nickname + "\"";
        return mvc.perform(post("/api/contacts").header("Authorization", bearer(user.accessToken()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"recipient\":\"" + recipient + "\"" + nick + "}"));
    }
}
