package com.example.checkout.checkout;

import java.util.List;
import java.util.UUID;

public record OrderRequested(
		UUID eventId,
		String eventType,
		int schemaVersion,
		String occurredAt,
		UUID checkoutSessionId,
		UUID customerId,
		List<OrderItem> items) {
	public static final String EVENT_TYPE = "OrderRequested";
	public static final int SCHEMA_VERSION = 1;

	public record OrderItem(String sku, int quantity) {
	}
}