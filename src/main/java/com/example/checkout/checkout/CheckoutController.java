package com.example.checkout.checkout;

import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/checkouts")
public class CheckoutController {

	private final CheckoutService checkouts;

	public CheckoutController(CheckoutService checkouts) {
		this.checkouts = checkouts;
	}

	@PostMapping
	public CheckoutView submit(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CheckoutRequest request) {
		return checkouts.submit(userId(jwt), request.cartId());
	}

	@GetMapping("/{id}")
	public CheckoutView getCheckout(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		return checkouts.getCheckout(userId(jwt), id);
	}

	private static UUID userId(Jwt jwt) {
		return UUID.fromString(jwt.getSubject());
	}
}
