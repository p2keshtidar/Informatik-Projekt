package de.frauas.girokonto.user;

import de.frauas.girokonto.auth.AuthResponse;
import de.frauas.girokonto.auth.AuthUser;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// Alles rund um den angemeldeten Nutzer. Wer das ist, steht im Token – nie in der URL.
@RestController
@RequestMapping("/api/users/me")
public class MeController {

    private final UserService userService;

    public MeController(UserService userService) {
        this.userService = userService;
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
}
