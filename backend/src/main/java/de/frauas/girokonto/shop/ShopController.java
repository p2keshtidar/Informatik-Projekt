package de.frauas.girokonto.shop;

import de.frauas.girokonto.auth.AuthUser;
import de.frauas.girokonto.shop.ShopDtos.MerchantDto;
import de.frauas.girokonto.shop.ShopDtos.ProductDto;
import de.frauas.girokonto.shop.ShopDtos.PurchaseDto;
import de.frauas.girokonto.shop.ShopDtos.PurchaseRequest;
import de.frauas.girokonto.shop.ShopDtos.SubscriptionDto;
import jakarta.validation.Valid;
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

@RestController
@RequestMapping("/api/shop")
public class ShopController {

    private final ShopService shop;

    public ShopController(ShopService shop) {
        this.shop = shop;
    }

    @GetMapping("/merchants")
    public List<MerchantDto> merchants() {
        return shop.merchants();
    }

    @GetMapping("/merchants/{id}/products")
    public List<ProductDto> products(@PathVariable Long id) {
        return shop.products(id);
    }

    @PostMapping("/purchases")
    @ResponseStatus(HttpStatus.CREATED)
    public PurchaseDto purchase(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody PurchaseRequest req) {
        return shop.purchase(me.id(), req);
    }

    @GetMapping("/subscriptions")
    public List<SubscriptionDto> subscriptions(@AuthenticationPrincipal AuthUser me) {
        return shop.subscriptions(me.id());
    }

    @DeleteMapping("/subscriptions/{id}")
    public SubscriptionDto cancel(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        return shop.cancel(me.id(), id);
    }
}
