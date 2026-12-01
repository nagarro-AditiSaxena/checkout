package com.example.checkout.cart;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/cart")
public class CartController {

	private final CartService carts;

	public CartController(CartService carts) {
		this.carts = carts;
	}

	@GetMapping
	public CartView getCart(@AuthenticationPrincipal Jwt jwt) {
		return carts.getCart(userId(jwt));
	}

	@PutMapping("/items/{sku}")
	public CartView setItem(@AuthenticationPrincipal Jwt jwt, @PathVariable String sku,
			@Valid @RequestBody SetCartItemRequest request) {
		return carts.setItem(userId(jwt), sku, request.quantity());
	}

	@DeleteMapping("/items/{sku}")
	public ResponseEntity<Void> removeItem(@AuthenticationPrincipal Jwt jwt, @PathVariable String sku) {
		carts.removeItem(userId(jwt), sku);
		return ResponseEntity.noContent().build();
	}

	private static UUID userId(Jwt jwt) {
		return UUID.fromString(jwt.getSubject());
	}
}
