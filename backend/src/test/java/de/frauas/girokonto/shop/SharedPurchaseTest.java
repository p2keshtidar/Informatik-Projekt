package de.frauas.girokonto.shop;

import de.frauas.girokonto.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// §3.3 Modell B: Händlerzahlung vom Gemeinschaftskonto, RESTRICTED nur bis Tageslimit, Abos nur vom Girokonto
class SharedPurchaseTest extends IntegrationTestBase {

    private static final long START = 1_000_000L;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void kaufVomGemeinschaftskontoUndRestrictedLimit() throws Exception {
        RegisteredUser anna = registerAndVerify();
        RegisteredUser ben = registerAndVerify();
        long konto = anlegen(anna, "Familie");
        mvc.perform(post("/api/shared-accounts/{id}/members", konto).header("Authorization", bearer(anna.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recipient\":\"" + ben.email() + "\",\"role\":\"RESTRICTED\",\"dailyLimitCents\":5000}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/shared-accounts/{id}/invitation", konto).header("Authorization", bearer(ben.accessToken()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"accept\": true}")).andExpect(status().isOk());
        mvc.perform(post("/api/shared-accounts/{id}/deposit", konto).header("Authorization", bearer(anna.accessToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amountCents\":20000,\"idempotencyKey\":\"d1\"}")).andExpect(status().isOk());

        // Anna (ADMIN): 45 € Wocheneinkauf vom Gemeinschaftskonto, Girokonto bleibt unberührt
        buy(anna, "REWE", "Wocheneinkauf", konto).andExpect(status().isCreated())
                .andExpect(jsonPath("$.newBalanceCents").value(20_000 - 4_500));
        assertEquals(START - 20_000, accountRepository.balanceOf(mainAccountId(anna.userId())));

        // Ben (RESTRICTED, 50 €/Tag): 45 € geht, danach 2,99 € auch, dann 45 € über dem Limit → 400
        buy(ben, "REWE", "Wocheneinkauf", konto).andExpect(status().isCreated());
        buy(ben, "REWE", "Wocheneinkauf", konto).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Tageslimit")));
        assertEquals(20_000 - 9_000, accountRepository.balanceOf(konto));
    }

    @Test
    void aboNurVomGirokontoFremdesKonto403() throws Exception {
        RegisteredUser anna = registerAndVerify();
        RegisteredUser carl = registerAndVerify();
        long konto = anlegen(anna, "Familie");
        buy(anna, "Netflix", "Standard-Abo", konto).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Abos nur vom Girokonto"));
        buy(carl, "REWE", "Getränke", konto).andExpect(status().isForbidden());
        // ohne accountId wie bisher vom Girokonto
        buy(anna, "REWE", "Getränke", null).andExpect(status().isCreated());
    }

    private long anlegen(RegisteredUser u, String name) throws Exception {
        String body = mvc.perform(post("/api/shared-accounts").header("Authorization", bearer(u.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("name", name, "model", "B"))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("id").asLong();
    }

    private ResultActions buy(RegisteredUser u, String merchant, String product, Long accountId) throws Exception {
        long productId = jdbc.queryForObject("""
                SELECT p.id FROM product p JOIN merchant m ON m.id = p.merchant_id
                 WHERE m.name = ? AND p.name = ?""", Long.class, merchant, product);
        Map<String, Object> req = new HashMap<>();
        req.put("productId", productId);
        req.put("idempotencyKey", UUID.randomUUID().toString());
        req.put("accountId", accountId);
        return mvc.perform(post("/api/shop/purchases").header("Authorization", bearer(u.accessToken()))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(req)));
    }
}
