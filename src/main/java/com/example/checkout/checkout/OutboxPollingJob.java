package com.example.checkout.checkout;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "checkout.outbox.publisher.enabled", havingValue = "true", matchIfMissing = true)
public class OutboxPollingJob {

	private static final Logger logger = LoggerFactory.getLogger(OutboxPollingJob.class);

	private final OutboxEventPublisher publisher;
	private final int batchSize;

	public OutboxPollingJob(OutboxEventPublisher publisher,
			@Value("${checkout.outbox.batch-size}") int batchSize) {
		this.publisher = publisher;
		this.batchSize = batchSize;
	}

	@Scheduled(fixedDelayString = "${checkout.outbox.poll-interval-ms}")
	public void publishPendingEvents() {
		for (int i = 0; i < batchSize; i++) {
			try {
				if (!publisher.publishNext()) {
					return;
				}
			} catch (RuntimeException exception) {
				logger.warn("Outbox publish failed; pending event will be retried", exception);
				return;
			}
		}
	}
}
