package com.example.checkout.cart;

import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/carts")
public class CartHistoryController {

	private final CartService carts;

	public CartHistoryController(CartService carts) {
		this.carts = carts;
	}

	@GetMapping
	public CartPageView getCarts(@AuthenticationPrincipal Jwt jwt,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return carts.getCarts(userId(jwt), page, size);
	}

	@GetMapping("/{cartId}")
	public CartView getCart(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID cartId) {
		return carts.getCart(userId(jwt), cartId);
	}

	private static UUID userId(Jwt jwt) {
		return UUID.fromString(jwt.getSubject());
	}
}