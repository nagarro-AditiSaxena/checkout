package com.example.checkout.checkout;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.apache.kafka.common.errors.ApiException;
import org.apache.kafka.common.errors.RetriableException;
import org.apache.kafka.common.errors.SerializationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OutboxEventPublisher {

	public enum PublishResult {
		NONE,
		PUBLISHED,
		RETRY_SCHEDULED,
		RETRIES_EXHAUSTED,
		NON_RETRIABLE_FAILURE
	}

	private static final Logger logger = LoggerFactory.getLogger(OutboxEventPublisher.class);
	private static final double JITTER_FRACTION = 0.2;
	private static final int MAX_ERROR_LENGTH = 1000;

	private final OutboxEventRepository outboxEvents;
	private final KafkaTemplate<String, OrderRequested> kafkaTemplate;
	private final String topic;
	private final long sendTimeoutMs;
	private final Clock clock;
	private final long initialBackoffMs;
	private final long maxBackoffMs;
	private final int maxAttempts;

	public OutboxEventPublisher(OutboxEventRepository outboxEvents,
			KafkaTemplate<String, OrderRequested> kafkaTemplate,
			@Value("${checkout.kafka.topic}") String topic,
			@Value("${checkout.outbox.send-timeout-ms}") long sendTimeoutMs,
			Clock clock,
			@Value("${checkout.outbox.retry.initial-backoff-ms}") long initialBackoffMs,
			@Value("${checkout.outbox.retry.max-backoff-ms}") long maxBackoffMs,
			@Value("${checkout.outbox.retry.max-attempts}") int maxAttempts) {
		if (initialBackoffMs <= 0 || maxBackoffMs < initialBackoffMs || maxAttempts <= 0) {
			throw new IllegalArgumentException("Outbox retry settings are invalid.");
		}
		this.outboxEvents = outboxEvents;
		this.kafkaTemplate = kafkaTemplate;
		this.topic = topic;
		this.sendTimeoutMs = sendTimeoutMs;
		this.clock = clock;
		this.initialBackoffMs = initialBackoffMs;
		this.maxBackoffMs = maxBackoffMs;
		this.maxAttempts = maxAttempts;
	}

	@Transactional
	public PublishResult publishNext() {
		OutboxEventEntity event = outboxEvents
				.findNextPendingForUpdate(OrderRequested.EVENT_TYPE, clock.instant()).orElse(null);
		if (event == null) {
			return PublishResult.NONE;
		}

		try {
			kafkaTemplate.send(topic, event.getCheckoutSessionId().toString(), event.getPayload())
					.get(sendTimeoutMs, TimeUnit.MILLISECONDS);
		} catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("Kafka publish was interrupted for event " + event.getEventId(), exception);
		} catch (ExecutionException | TimeoutException | RuntimeException exception) {
			return recordFailure(event, exception);
		}

		event.markPublished(clock.instant());
		outboxEvents.save(event);
		return PublishResult.PUBLISHED;
	}

	Duration backoffFor(int attempts) {
		double exponential = initialBackoffMs * Math.pow(2, Math.min(attempts - 1, 30));
		double jitter = 1 + ThreadLocalRandom.current().nextDouble(-JITTER_FRACTION, JITTER_FRACTION);
		long delayMs = (long) Math.min(exponential * jitter, maxBackoffMs);
		return Duration.ofMillis(Math.max(delayMs, 1));
	}

	private PublishResult recordFailure(OutboxEventEntity event, Exception failure) {
		Instant failedAt = clock.instant();
		String error = describe(failure);
		int attempt = event.getAttempts() + 1;

		if (!isRetriable(failure)) {
			event.markFailed(failedAt, error);
			outboxEvents.save(event);
			logger.error("Outbox event {} marked FAILED after non-retriable error: {}", event.getEventId(), error);
			return PublishResult.NON_RETRIABLE_FAILURE;
		}
		if (attempt >= maxAttempts) {
			event.markFailed(failedAt, error);
			outboxEvents.save(event);
			logger.error("Outbox event {} marked FAILED after {} attempts: {}", event.getEventId(), attempt, error);
			return PublishResult.RETRIES_EXHAUSTED;
		}

		Instant nextAttemptAt = failedAt.plus(backoffFor(attempt));
		event.recordFailure(failedAt, error, nextAttemptAt);
		outboxEvents.save(event);
		logger.warn("Outbox event {} publish attempt {} failed; next attempt at {}: {}",
				event.getEventId(), attempt, nextAttemptAt, error);
		return PublishResult.RETRY_SCHEDULED;
	}

	// Only errors Kafka or serialization identify as permanent for this record are non-retriable.
	// Unknown errors stay retriable so a systemic fault cannot mark every event FAILED at once.
	private static boolean isRetriable(Throwable failure) {
		for (Throwable cause = failure; cause != null; cause = cause.getCause() == cause ? null : cause.getCause()) {
			if (cause instanceof SerializationException
					|| (cause instanceof ApiException && !(cause instanceof RetriableException))) {
				return false;
			}
		}
		return true;
	}

	private static String describe(Throwable failure) {
		Throwable root = failure;
		while (root.getCause() != null && root.getCause() != root) {
			root = root.getCause();
		}
		String message = root.getClass().getSimpleName() + ": " + root.getMessage();
		return message.length() <= MAX_ERROR_LENGTH ? message : message.substring(0, MAX_ERROR_LENGTH);
	}
}
