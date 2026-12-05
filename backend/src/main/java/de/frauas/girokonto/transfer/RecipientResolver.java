package de.frauas.girokonto.transfer;

import de.frauas.girokonto.account.Account;
import de.frauas.girokonto.account.AccountRepository;
import de.frauas.girokonto.common.ApiException;
import de.frauas.girokonto.common.Iban;
import de.frauas.girokonto.user.AppUser;
import de.frauas.girokonto.user.AppUserRepository;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Optional;

// Findet zu einer Eingabe (IBAN, E-Mail oder Telefon) den Empfänger und sein Girokonto.
// Nur systeminterne Überweisungen (§2): wer kein aktiver PHD-Kontor-Nutzer ist, ist nicht erreichbar.
@Component
public class RecipientResolver {

    static final String NOT_FOUND = "Empfänger ist kein PHD-Kontor-Nutzer";

    public record Recipient(AppUser user, Account account) {
        public String name() {
            return user.getFirstName() + " " + user.getLastName();
        }
    }

    private final AccountRepository accounts;
    private final AppUserRepository users;

    public RecipientResolver(AccountRepository accounts, AppUserRepository users) {
        this.accounts = accounts;
        this.users = users;
    }

    public Recipient resolve(String input) {
        String text = input == null ? "" : input.trim();
        Optional<Account> account;
        if (text.contains("@")) {
            account = accounts.findActiveMainByEmail(text.toLowerCase(Locale.ROOT));
        } else if (Iban.isValid(text)) {
            account = accounts.findActiveMainByIban(text.replace(" ", "").toUpperCase(Locale.ROOT));
        } else {
            // Telefon wie bei der Registrierung normalisiert: Leerzeichen, / und - weg
            account = accounts.findActiveMainByPhone(text.replaceAll("[\\s/-]", ""));
        }
        Account a = account.orElseThrow(() -> ApiException.notFound(NOT_FOUND));
        AppUser user = users.findById(a.getOwnerId()).orElseThrow(() -> ApiException.notFound(NOT_FOUND));
        return new Recipient(user, a);
    }

    // DE89370400440532013000 → DE89 **** 3000
    static String maskIban(String iban) {
        if (iban == null || iban.length() < 8) {
            return iban;
        }
        return iban.substring(0, 4) + " **** " + iban.substring(iban.length() - 4);
    }
}
