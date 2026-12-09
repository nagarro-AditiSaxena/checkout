package com.example.checkout.checkout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.apache.kafka.common.errors.RecordTooLargeException;
import org.apache.kafka.common.errors.SerializationException;
import org.apache.kafka.common.errors.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

import com.example.checkout.checkout.OutboxEventPublisher.PublishResult;

class OutboxEventPublisherTests {

	private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
	private static final int MAX_ATTEMPTS = 3;

	private OutboxEventRepository repository;
	private KafkaTemplate<String, OrderRequested> kafkaTemplate;
	private OutboxEventPublisher publisher;
	private OutboxEventEntity event;

	@BeforeEach
	@SuppressWarnings("unchecked")
	void setUp() {
		repository = mock(OutboxEventRepository.class);
		kafkaTemplate = mock(KafkaTemplate.class);
		publisher = new OutboxEventPublisher(repository, kafkaTemplate, "checkout-events", 100,
				Clock.fixed(NOW, ZoneOffset.UTC), 1000, 300_000, MAX_ATTEMPTS);
		event = newEvent();
		when(repository.findNextPendingForUpdate(OrderRequested.EVENT_TYPE, NOW)).thenReturn(Optional.of(event));
	}

	@AfterEach
	void clearInterrupt() {
		Thread.interrupted();
	}

	@Test
	void publishesPendingEventAndMarksItPublished() {
		when(kafkaTemplate.send(eq("checkout-events"), eq(event.getCheckoutSessionId().toString()), any()))
				.thenReturn(CompletableFuture.completedFuture(mock(SendResult.class)));

		assertEquals(PublishResult.PUBLISHED, publisher.publishNext());

		assertEquals("PUBLISHED", event.getStatus());
		assertEquals(NOW, event.getPublishedAt());
		assertEquals(1, event.getAttempts());
		verify(repository).save(event);
	}

	@Test
	void returnsNoneWhenNothingIsDue() {
		when(repository.findNextPendingForUpdate(OrderRequested.EVENT_TYPE, NOW)).thenReturn(Optional.empty());

		assertEquals(PublishResult.NONE, publisher.publishNext());

		verifyNoInteractions(kafkaTemplate);
		verify(repository, never()).save(any());
	}

	@Test
	void retriableFailureSchedulesNextAttemptWithBackoff() {
		failSendWith(new TimeoutException("broker unavailable"));

		assertEquals(PublishResult.RETRY_SCHEDULED, publisher.publishNext());

		assertEquals("PENDING", event.getStatus());
		assertEquals(1, event.getAttempts());
		assertEquals(NOW, event.getLastAttemptAt());
		assertTrue(event.getLastError().contains("broker unavailable"));
		Duration delay = Duration.between(NOW, event.getNextAttemptAt());
		assertTrue(delay.toMillis() >= 800 && delay.toMillis() <= 1200, "delay was " + delay);
		verify(repository).save(event);
	}

	@Test
	void backoffGrowsExponentiallyWithJitterAndIsCapped() {
		for (int i = 0; i < 50; i++) {
			long second = publisher.backoffFor(2).toMillis();
			assertTrue(second >= 1600 && second <= 2400, "attempt 2 delay was " + second);
			assertTrue(publisher.backoffFor(14).toMillis() <= 300_000);
			assertTrue(publisher.backoffFor(1000).toMillis() <= 300_000);
		}
	}

	@Test
	void sendTimeoutIsTreatedAsRetriable() {
		when(kafkaTemplate.send(any(String.class), any(String.class), any()))
				.thenReturn(new CompletableFuture<>());

		assertEquals(PublishResult.RETRY_SCHEDULED, publisher.publishNext());

		assertEquals("PENDING", event.getStatus());
		assertEquals(1, event.getAttempts());
	}

	@Test
	void eventBecomesFailedAfterMaximumAttempts() {
		failSendWith(new TimeoutException("broker unavailable"));

		assertEquals(PublishResult.RETRY_SCHEDULED, publisher.publishNext());
		assertEquals(PublishResult.RETRY_SCHEDULED, publisher.publishNext());
		assertEquals(PublishResult.RETRIES_EXHAUSTED, publisher.publishNext());

		assertEquals("FAILED", event.getStatus());
		assertEquals(MAX_ATTEMPTS, event.getAttempts());
		assertTrue(event.getLastError().contains("broker unavailable"));
	}

	@Test
	void nonRetriableKafkaErrorFailsImmediately() {
		failSendWith(new RecordTooLargeException("too big"));

		assertEquals(PublishResult.NON_RETRIABLE_FAILURE, publisher.publishNext());

		assertEquals("FAILED", event.getStatus());
		assertEquals(1, event.getAttempts());
		verify(repository).save(event);
	}

	@Test
	void serializationErrorFailsImmediately() {
		failSendWith(new SerializationException("cannot serialize"));

		assertEquals(PublishResult.NON_RETRIABLE_FAILURE, publisher.publishNext());

		assertEquals("FAILED", event.getStatus());
	}

	@Test
	void synchronousSendExceptionIsRetriable() {
		when(kafkaTemplate.send(any(String.class), any(String.class), any()))
				.thenThrow(new org.apache.kafka.common.KafkaException("Failed to construct kafka producer"));

		assertEquals(PublishResult.RETRY_SCHEDULED, publisher.publishNext());

		assertEquals("PENDING", event.getStatus());
	}

	@Test
	void interruptionRestoresFlagAndRecordsNoAttempt() {
		Thread.currentThread().interrupt();
		when(kafkaTemplate.send(any(String.class), any(String.class), any()))
				.thenReturn(new CompletableFuture<>());

		assertThrows(IllegalStateException.class, () -> publisher.publishNext());

		assertTrue(Thread.currentThread().isInterrupted());
		assertEquals("PENDING", event.getStatus());
		assertEquals(0, event.getAttempts());
		assertNull(event.getLastError());
		verify(repository, never()).save(any());
	}

	@Test
	void invalidRetrySettingsAreRejected() {
		assertThrows(IllegalArgumentException.class, () -> new OutboxEventPublisher(repository, kafkaTemplate,
				"t", 100, Clock.systemUTC(), 1000, 500, 3));
		assertFalse(event.getStatus().isEmpty());
	}

	private void failSendWith(Throwable failure) {
		when(kafkaTemplate.send(any(String.class), any(String.class), any()))
				.thenReturn(CompletableFuture.failedFuture(failure));
	}

	private static OutboxEventEntity newEvent() {
		UUID eventId = UUID.randomUUID();
		UUID sessionId = UUID.randomUUID();
		OrderRequested payload = new OrderRequested(eventId, OrderRequested.EVENT_TYPE, 1, NOW.toString(),
				sessionId, UUID.randomUUID(), List.of(new OrderRequested.OrderItem("SKU-123", 1)));
		return new OutboxEventEntity(eventId, OrderRequested.EVENT_TYPE, 1, sessionId, payload, NOW);
	}
}
