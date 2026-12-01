package com.example.checkout.checkout;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record CheckoutView(UUID id, UUID sourceCartId, String status, Instant createdAt,
		List<CheckoutItemView> items) {
}
