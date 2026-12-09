package com.example.checkout.checkout;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.example.checkout.checkout.OutboxEventPublisher.PublishResult;

@Component
@ConditionalOnProperty(name = "checkout.outbox.publisher.enabled", havingValue = "true", matchIfMissing = true)
public class OutboxPollingJob {

	private static final Logger logger = LoggerFactory.getLogger(OutboxPollingJob.class);

	private final OutboxEventPublisher publisher;
	private final int batchSize;
	private final int maxConsecutiveFailures;

	public OutboxPollingJob(OutboxEventPublisher publisher,
			@Value("${checkout.outbox.batch-size}") int batchSize,
			@Value("${checkout.outbox.retry.max-consecutive-failures}") int maxConsecutiveFailures) {
		this.publisher = publisher;
		this.batchSize = batchSize;
		this.maxConsecutiveFailures = maxConsecutiveFailures;
	}

	@Scheduled(fixedDelayString = "${checkout.outbox.poll-interval-ms}")
	public void publishPendingEvents() {
		int consecutiveFailures = 0;
		for (int i = 0; i < batchSize; i++) {
			PublishResult result;
			try {
				result = publisher.publishNext();
			} catch (RuntimeException exception) {
				logger.warn("Outbox publish could not be processed; pending event will be retried", exception);
				return;
			}

			switch (result) {
				case NONE -> {
					return;
				}
				case PUBLISHED -> consecutiveFailures = 0;
				case RETRY_SCHEDULED, RETRIES_EXHAUSTED -> {
					consecutiveFailures++;
					if (consecutiveFailures >= maxConsecutiveFailures) {
						logger.warn("Stopping outbox batch after {} consecutive retriable failures",
								consecutiveFailures);
						return;
					}
				}
				case NON_RETRIABLE_FAILURE -> {
					// The event is FAILED; keep processing the other eligible events.
				}
			}
		}
	}
}
