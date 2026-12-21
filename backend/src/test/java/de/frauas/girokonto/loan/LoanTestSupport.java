package de.frauas.girokonto.loan;

import com.fasterxml.jackson.databind.JsonNode;
import de.frauas.girokonto.IntegrationTestBase;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// gemeinsame Hilfen für AffordabilityTest und LoanTest
abstract class LoanTestSupport extends IntegrationTestBase {

    static final long START = 1_000_000L;   // 10.000,00 € Startguthaben

    RegisteredUser mitGehalt(long cents) throws Exception {
        RegisteredUser u = registerAndVerify();
        mvc.perform(put("/api/users/me/salary").header("Authorization", bearer(u.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"monthlySalaryCents\":" + cents + "}"))
                .andExpect(status().isOk());
        return u;
    }

    Map<String, Object> body(String purpose, long amount, int months, long fixed, long other) {
        Map<String, Object> m = new HashMap<>();
        m.put("purpose", purpose);
        m.put("amountCents", amount);
        m.put("termMonths", months);
        m.put("fixedExpensesCents", fixed);
        m.put("otherObligationsCents", other);
        return m;
    }

    ResultActions angebot(RegisteredUser u, String purpose, long amount, int months, long fixed, long other)
            throws Exception {
        return mvc.perform(post("/api/loans/offer").header("Authorization", bearer(u.accessToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body(purpose, amount, months, fixed, other))));
    }

    ResultActions abschliessen(RegisteredUser u, String purpose, long amount, int months, long fixed, long other,
                               String key) throws Exception {
        Map<String, Object> m = body(purpose, amount, months, fixed, other);
        m.put("idempotencyKey", key);
        return mvc.perform(post("/api/loans").header("Authorization", bearer(u.accessToken()))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(m)));
    }

    ResultActions abschliessen(RegisteredUser u, String purpose, long amount, int months) throws Exception {
        return abschliessen(u, purpose, amount, months, 0, 0, UUID.randomUUID().toString());
    }

    long idAus(ResultActions r) throws Exception {
        JsonNode node = json.readTree(r.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        return node.get("id").asLong();
    }
}
