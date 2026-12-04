package de.frauas.girokonto.card;

import de.frauas.girokonto.config.SecurityProperties;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

// AES-256-GCM für sensible Felder (§8): Kartennummer und CVC.
// Ergebnis = Base64( 12 Byte zufälliger IV | Chiffrat mit 16 Byte Prüfwert ).
// Derselbe Text ergibt jedes Mal ein anderes Ergebnis (neuer IV), wer den Wert verändert,
// bekommt beim Entschlüsseln einen Fehler (Prüfwert).
@Component
public class CardCrypto {

    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final SecretKey key;

    public CardCrypto(SecurityProperties.Card props) {
        byte[] raw;
        try {
            raw = Base64.getDecoder().decode(props.key());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new IllegalStateException("app.card.key muss Base64 sein", e);
        }
        if (raw.length != 32) {
            throw new IllegalStateException("app.card.key muss genau 32 Byte (256 Bit) lang sein, ist " + raw.length);
        }
        this.key = new SecretKeySpec(raw, "AES");
    }

    public String encrypt(String plain) {
        try {
            byte[] iv = new byte[IV_BYTES];
            RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(
                    ByteBuffer.allocate(iv.length + encrypted.length).put(iv).put(encrypted).array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Verschlüsseln fehlgeschlagen", e);
        }
    }

    public String decrypt(String stored) {
        try {
            byte[] all = Base64.getDecoder().decode(stored);
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, all, 0, IV_BYTES));
            byte[] plain = cipher.doFinal(all, IV_BYTES, all.length - IV_BYTES);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("Entschlüsseln fehlgeschlagen (falscher Schlüssel oder Wert verändert)", e);
        }
    }
}
