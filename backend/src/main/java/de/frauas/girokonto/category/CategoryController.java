package de.frauas.girokonto.category;

import de.frauas.girokonto.auth.AuthUser;
import de.frauas.girokonto.category.CategoryService.CategoryDto;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

// §3.1 Kategorien – Beispiele in docs/api-karte-kategorien.md
@RestController
public class CategoryController {

    public record CreateRequest(@NotBlank @Size(max = 30) String name) {
    }

    public record SetRequest(@NotBlank @Size(max = 30) String category) {
    }

    private final CategoryService categories;

    public CategoryController(CategoryService categories) {
        this.categories = categories;
    }

    @GetMapping("/api/categories")
    public List<CategoryDto> list(@AuthenticationPrincipal AuthUser me) {
        return categories.list(me.id());
    }

    @PostMapping("/api/categories")
    @ResponseStatus(HttpStatus.CREATED)
    public CategoryDto create(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody CreateRequest req) {
        return categories.create(me.id(), req.name());
    }

    // Umsatz umkategorisieren: { "category": "Freizeit" } → 204
    @PutMapping("/api/bookings/{id}/category")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setCategory(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                            @Valid @RequestBody SetRequest req) {
        categories.setCategory(me.id(), id, req.category());
    }
}
