package de.frauas.girokonto.contact;

import de.frauas.girokonto.auth.AuthUser;
import de.frauas.girokonto.contact.ContactService.ContactDto;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

// §2 Adressbuch – Beispiele in docs/api-adressbuch-loeschen.md
@RestController
@RequestMapping("/api/contacts")
public class ContactController {

    // recipient = IBAN, E-Mail oder Telefonnummer (wie bei der Überweisung)
    public record AddRequest(@NotBlank @Size(max = 100) String recipient, @Size(max = 100) String nickname) {
    }

    private final ContactService contacts;

    public ContactController(ContactService contacts) {
        this.contacts = contacts;
    }

    @GetMapping
    public List<ContactDto> list(@AuthenticationPrincipal AuthUser me) {
        return contacts.list(me.id());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ContactDto add(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody AddRequest req) {
        return contacts.add(me.id(), req.recipient(), req.nickname());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        contacts.delete(me.id(), id);
    }
}
