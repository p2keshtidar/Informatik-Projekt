package de.frauas.girokonto.user;

import de.frauas.girokonto.auth.AuthResponse;
import de.frauas.girokonto.auth.PasswordPolicy;
import de.frauas.girokonto.auth.TokenService;
import de.frauas.girokonto.common.ApiException;
import de.frauas.girokonto.mail.MailCodeService;
import de.frauas.girokonto.mail.MailPurpose;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.Period;
import java.util.Locale;

// Profil des angemeldeten Nutzers: ansehen, ändern, Passwort und E-Mail ändern (§1 Profilverwaltung)
@Service
public class UserService {

    private static final int MIN_AGE = 18;   // wie bei der Registrierung

    private final AppUserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokens;
    private final MailCodeService mailCodes;
    private final Clock clock;

    public UserService(AppUserRepository users, PasswordEncoder passwordEncoder, TokenService tokens,
                       MailCodeService mailCodes, Clock clock) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.tokens = tokens;
        this.mailCodes = mailCodes;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public UserDto me(Long userId) {
        return UserDto.from(load(userId));
    }

    // Vorname, Nachname, Telefon, Geburtsdatum. Telefon muss eindeutig bleiben (409).
    @Transactional
    public UserDto updateProfile(Long userId, UpdateProfileRequest req) {
        AppUser user = load(userId);
        String phone = normalizePhone(req.phone());

        if (Period.between(req.birthDate(), LocalDate.now(clock)).getYears() < MIN_AGE) {
            throw ApiException.badRequest("Ein Konto gibt es erst ab 18 Jahren");
        }
        if (users.existsByPhoneAndIdNot(phone, userId)) {
            throw ApiException.conflict("Diese Telefonnummer wird schon verwendet");
        }
        user.setFirstName(req.firstName().trim());
        user.setLastName(req.lastName().trim());
        user.setPhone(phone);
        user.setBirthDate(req.birthDate());
        return UserDto.from(user);
    }

    // Altes Passwort prüfen, neues nach den Regeln setzen. Danach sind alle bisherigen Anmeldungen
    // ungültig (alle Geräte). Dieses Gerät bekommt neue Tokens zurück und bleibt angemeldet.
    @Transactional
    public AuthResponse changePassword(Long userId, ChangePasswordRequest req) {
        AppUser user = load(userId);
        if (!passwordEncoder.matches(req.currentPassword(), user.getPasswordHash())) {
            throw ApiException.badRequest("Das aktuelle Passwort ist falsch");
        }
        if (req.currentPassword().equals(req.newPassword())) {
            throw ApiException.badRequest("Das neue Passwort muss sich vom alten unterscheiden");
        }
        PasswordPolicy.check(req.newPassword(), user.getEmail(), user.getFirstName(), user.getLastName());

        user.setPasswordHash(passwordEncoder.encode(req.newPassword()));
        user.setTokenVersion(user.getTokenVersion() + 1);   // alle alten Access-Tokens werden ungültig
        tokens.revokeAll(user.getId());                     // alle Refresh-Tokens auch
        mailCodes.notice(user, "PHD Kontor: Passwort geändert",
                "dein Passwort wurde gerade geändert. Warst du das nicht, melde dich bitte sofort bei uns.");

        return new AuthResponse(tokens.createAccessToken(user), tokens.createRefreshToken(user), UserDto.from(user));
    }

    // Schritt 1: neue Adresse merken und einen Code an SIE schicken. Angemeldet wird weiter mit der alten.
    @Transactional
    public void requestEmailChange(Long userId, ChangeEmailRequest req) {
        AppUser user = load(userId);
        String email = normalizeEmail(req.email());
        if (email.equals(user.getEmail())) {
            throw ApiException.badRequest("Das ist schon deine E-Mail-Adresse");
        }
        if (users.existsByEmailIgnoreCase(email)) {
            throw ApiException.conflict("Diese E-Mail-Adresse wird schon verwendet");
        }
        user.setPendingEmail(email);
        users.saveAndFlush(user);   // MailCodeService liest pendingEmail
        mailCodes.send(user, MailPurpose.EMAIL_CHANGE);
    }

    // Schritt 2: Code prüfen, dann gilt die neue Adresse. Die alte bekommt einen Hinweis.
    @Transactional
    public UserDto confirmEmailChange(Long userId, ConfirmEmailRequest req) {
        AppUser user = load(userId);
        String newEmail = user.getPendingEmail();
        if (newEmail == null) {
            throw ApiException.badRequest("Es gibt keine offene Änderung der E-Mail-Adresse");
        }
        if (!mailCodes.verify(user, MailPurpose.EMAIL_CHANGE, req.code())) {
            throw ApiException.badRequest("Der Code ist falsch oder abgelaufen");
        }
        // falls jemand die Adresse in der Zwischenzeit registriert hat
        if (users.existsByEmailIgnoreCase(newEmail)) {
            user.setPendingEmail(null);
            throw ApiException.conflict("Diese E-Mail-Adresse wird schon verwendet");
        }
        mailCodes.notice(user, "PHD Kontor: E-Mail-Adresse geändert",
                "deine E-Mail-Adresse wurde gerade auf " + newEmail + " geändert. "
                        + "Warst du das nicht, melde dich bitte sofort bei uns.");
        user.setEmail(newEmail);
        user.setPendingEmail(null);
        return UserDto.from(user);
    }

    // §3.1 monatliches Gehalt (kommt beim Monatslauf, SalaryJob)
    @Transactional
    public UserDto changeSalary(Long userId, ChangeSalaryRequest req) {
        AppUser user = load(userId);
        user.setMonthlySalaryCents(req.monthlySalaryCents());
        return UserDto.from(user);
    }

    private AppUser load(Long userId) {
        // kann nur passieren, wenn der Nutzer gelöscht wurde, während der Token noch gilt
        return users.findById(userId).orElseThrow(() -> ApiException.unauthorized("Bitte erneut anmelden"));
    }

    // genauso wie in AuthService: Leerzeichen weg, alles klein
    static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    // genauso wie in AuthService.register(): Leerzeichen, / und - entfernen
    static String normalizePhone(String phone) {
        return phone.replaceAll("[\\s/-]", "");
    }
}
