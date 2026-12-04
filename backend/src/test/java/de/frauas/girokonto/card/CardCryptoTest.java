package de.frauas.girokonto.card;

import de.frauas.girokonto.config.SecurityProperties;
import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// AES-256-GCM und Luhn ohne Datenbank
class CardCryptoTest {

    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);
    private final CardCrypto crypto = new CardCrypto(new SecurityProperties.Card(KEY));

    @Test
    void verschluesseltIstNichtKlartext() {
        String encrypted = crypto.encrypt("5400121234567890");
        assertFalse(encrypted.contains("5400121234567890"));
        assertFalse(encrypted.contains("7890"));
    }

    @Test
    void zweimalVerschluesseltIstVerschieden() {
        assertNotEquals(crypto.encrypt("123"), crypto.encrypt("123"));
    }

    @Test
    void entschluesselnErgibtOriginal() {
        assertEquals("5400121234567890", crypto.decrypt(crypto.encrypt("5400121234567890")));
        assertEquals("007", crypto.decrypt(crypto.encrypt("007")));
    }

    @Test
    void veraenderterWertWirdErkannt() {
        byte[] bytes = Base64.getDecoder().decode(crypto.encrypt("5400121234567890"));
        bytes[bytes.length - 1] ^= 1;
        String manipuliert = Base64.getEncoder().encodeToString(bytes);
        assertThrows(IllegalStateException.class, () -> crypto.decrypt(manipuliert));
    }

    @Test
    void andererSchluesselKannNichtEntschluesseln() {
        byte[] other = new byte[32];
        other[0] = 1;
        CardCrypto fremd = new CardCrypto(new SecurityProperties.Card(Base64.getEncoder().encodeToString(other)));
        String encrypted = crypto.encrypt("123");
        assertThrows(IllegalStateException.class, () -> fremd.decrypt(encrypted));
    }

    @Test
    void schluesselMussGenau32ByteSein() {
        String zuKurz = Base64.getEncoder().encodeToString(new byte[16]);
        assertThrows(IllegalStateException.class, () -> new CardCrypto(new SecurityProperties.Card(zuKurz)));
    }

    @Test
    void luhnPruefziffer() {
        // bekanntes Beispiel: 7992739871 → Prüfziffer 3
        assertEquals(3, CardService.luhnCheckDigit("7992739871"));
        assertTrue(CardService.luhnValid("79927398713"));
        assertFalse(CardService.luhnValid("79927398710"));

        for (int i = 0; i < 100; i++) {
            String pan = CardService.newPan();
            assertEquals(16, pan.length());
            assertTrue(pan.startsWith(CardService.BIN));
            assertTrue(CardService.luhnValid(pan), pan);
        }
    }
}
