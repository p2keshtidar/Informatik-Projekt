package de.frauas.girokonto.user;

import de.frauas.girokonto.auth.AuthResponse;
import de.frauas.girokonto.auth.AuthUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

// Alles rund um den angemeldeten Nutzer. Wer das ist, steht im Token – nie in der URL.
@RestController
@RequestMapping("/api/users/me")
public class MeController {

    private final UserService userService;
    private final AccountDeletionService deletion;

    public MeController(UserService userService, AccountDeletionService deletion) {
        this.userService = userService;
        this.deletion = deletion;
    }

    @GetMapping
    public UserDto me(@AuthenticationPrincipal AuthUser me) {
        return userService.me(me.id());
    }

    @PutMapping
    public UserDto update(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody UpdateProfileRequest req) {
        return userService.updateProfile(me.id(), req);
    }

    // Antwort wie beim Login: neue Tokens, die alten gelten nicht mehr
    @PutMapping("/password")
    public AuthResponse changePassword(@AuthenticationPrincipal AuthUser me,
                                       @Valid @RequestBody ChangePasswordRequest req) {
        return userService.changePassword(me.id(), req);
    }

    // Schritt 1: Code an die neue Adresse → 202, die Adresse ist noch nicht geändert
    @PutMapping("/email")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void requestEmailChange(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody ChangeEmailRequest req) {
        userService.requestEmailChange(me.id(), req);
    }

    // Schritt 2: Code bestätigen → ab jetzt gilt die neue Adresse
    @PostMapping("/email/confirm")
    public UserDto confirmEmailChange(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody ConfirmEmailRequest req) {
        return userService.confirmEmailChange(me.id(), req);
    }

    // monatliches Gehalt in Cent, 0 bis 1.000.000
    @PutMapping("/salary")
    public UserDto changeSalary(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody ChangeSalaryRequest req) {
        return userService.changeSalary(me.id(), req);
    }

    // §1 Kontolöschung: Voraussetzungen für die App (possible + reasons)
    @GetMapping("/deletion-check")
    public AccountDeletionService.Check deletionCheck(@AuthenticationPrincipal AuthUser me) {
        return deletion.check(me.id());
    }

    // §1 Kontolöschung mit Passwort → 204. Danach gelten keine Tokens mehr.
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody DeleteAccountRequest req) {
        deletion.delete(me.id(), req.password());
    }
}
