package com.example.checkout.checkout;

import java.time.Instant;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OutboxEventPublisher {

	private final OutboxEventRepository outboxEvents;
	private final KafkaTemplate<String, OrderRequested> kafkaTemplate;
	private final String topic;
	private final long sendTimeoutMs;

	public OutboxEventPublisher(OutboxEventRepository outboxEvents,
			KafkaTemplate<String, OrderRequested> kafkaTemplate,
			@Value("${checkout.kafka.topic}") String topic,
			@Value("${checkout.outbox.send-timeout-ms}") long sendTimeoutMs) {
		this.outboxEvents = outboxEvents;
		this.kafkaTemplate = kafkaTemplate;
		this.topic = topic;
		this.sendTimeoutMs = sendTimeoutMs;
	}

	@Transactional
	public boolean publishNext() {
		OutboxEventEntity event = outboxEvents.findNextPendingForUpdate(OrderRequested.EVENT_TYPE).orElse(null);
		if (event == null) {
			return false;
		}

		try {
			kafkaTemplate.send(topic, event.getCheckoutSessionId().toString(), event.getPayload())
					.get(sendTimeoutMs, TimeUnit.MILLISECONDS);
		} catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("Kafka publish was interrupted for event " + event.getEventId(), exception);
		} catch (ExecutionException | TimeoutException exception) {
			throw new IllegalStateException("Kafka publish failed for event " + event.getEventId(), exception);
		}

		event.markPublished(Instant.now());
		outboxEvents.save(event);
		return true;
	}
}
