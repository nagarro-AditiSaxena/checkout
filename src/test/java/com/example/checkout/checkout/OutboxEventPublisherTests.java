package com.example.checkout.checkout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

class OutboxEventPublisherTests {

	private final OutboxEventRepository outboxEvents = mock(OutboxEventRepository.class);
	@SuppressWarnings("unchecked")
	private final KafkaTemplate<String, OrderRequested> kafkaTemplate = mock(KafkaTemplate.class);
	private final OutboxEventPublisher publisher = new OutboxEventPublisher(
			outboxEvents, kafkaTemplate, "checkout-events", 5000);

	@Test
	void publishesUsingSessionKeyAndMarksEventPublishedAfterAcknowledgement() {
		OutboxEventEntity event = event();
		CompletableFuture<SendResult<String, OrderRequested>> acknowledged = CompletableFuture.completedFuture(null);
		when(outboxEvents.findNextPendingForUpdate(OrderRequested.EVENT_TYPE)).thenReturn(Optional.of(event));
		when(kafkaTemplate.send(eq("checkout-events"), eq(event.getCheckoutSessionId().toString()), eq(event.getPayload())))
				.thenReturn(acknowledged);

		assertTrue(publisher.publishNext());

		assertEquals("PUBLISHED", event.getStatus());
		assertNotNull(event.getPublishedAt());
		verify(outboxEvents).save(event);
	}

	@Test
	void leavesEventPendingWhenKafkaDoesNotAcknowledge() {
		OutboxEventEntity event = event();
		CompletableFuture<SendResult<String, OrderRequested>> failed = new CompletableFuture<>();
		failed.completeExceptionally(new IllegalStateException("broker unavailable"));
		when(outboxEvents.findNextPendingForUpdate(OrderRequested.EVENT_TYPE)).thenReturn(Optional.of(event));
		when(kafkaTemplate.send(eq("checkout-events"), eq(event.getCheckoutSessionId().toString()), eq(event.getPayload())))
				.thenReturn(failed);

		assertThrows(IllegalStateException.class, publisher::publishNext);

		assertEquals("PENDING", event.getStatus());
		assertNull(event.getPublishedAt());
		verify(outboxEvents, never()).save(event);
	}

	@Test
	void returnsFalseWhenNoPendingOrderRequestExists() {
		when(outboxEvents.findNextPendingForUpdate(OrderRequested.EVENT_TYPE)).thenReturn(Optional.empty());

		assertFalse(publisher.publishNext());

		verifyNoInteractions(kafkaTemplate);
	}

	private static OutboxEventEntity event() {
		UUID sessionId = UUID.randomUUID();
		UUID eventId = UUID.randomUUID();
		OrderRequested payload = new OrderRequested(eventId, OrderRequested.EVENT_TYPE,
				OrderRequested.SCHEMA_VERSION, Instant.now().toString(), sessionId, UUID.randomUUID(),
				List.of(new OrderRequested.OrderItem("SKU-123", 2)));
		return new OutboxEventEntity(eventId, OrderRequested.EVENT_TYPE, OrderRequested.SCHEMA_VERSION,
				sessionId, payload, Instant.now());
	}
}
