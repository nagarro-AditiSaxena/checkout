package com.example.checkout.checkout;

import java.util.List;
import java.util.UUID;

public record CheckoutSessionSubmitted(
		UUID eventId,
		String eventType,
		int schemaVersion,
		String occurredAt,
		UUID checkoutSessionId,
		UUID customerId,
		List<CheckoutEventItem> items) {

	public record CheckoutEventItem(String sku, int quantity) {
	}
}
