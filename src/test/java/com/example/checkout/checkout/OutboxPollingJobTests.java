package com.example.checkout.checkout;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

import com.example.checkout.checkout.OutboxEventPublisher.PublishResult;

class OutboxPollingJobTests {

	private final OutboxEventPublisher publisher = mock(OutboxEventPublisher.class);
	private final OutboxPollingJob job = new OutboxPollingJob(publisher, 10, 3);

	@Test
	void stopsAfterThreeConsecutiveRetriableFailures() {
		when(publisher.publishNext()).thenReturn(PublishResult.RETRY_SCHEDULED);

		job.publishPendingEvents();

		verify(publisher, times(3)).publishNext();
	}

	@Test
	void continuesAfterNonRetriableFailure() {
		when(publisher.publishNext()).thenReturn(PublishResult.NON_RETRIABLE_FAILURE,
				PublishResult.NON_RETRIABLE_FAILURE, PublishResult.NON_RETRIABLE_FAILURE,
				PublishResult.PUBLISHED, PublishResult.NONE);

		job.publishPendingEvents();

		verify(publisher, times(5)).publishNext();
	}

	@Test
	void successResetsTheConsecutiveFailureCounter() {
		when(publisher.publishNext()).thenReturn(PublishResult.RETRY_SCHEDULED, PublishResult.RETRY_SCHEDULED,
				PublishResult.PUBLISHED, PublishResult.RETRY_SCHEDULED, PublishResult.RETRY_SCHEDULED,
				PublishResult.NONE);

		job.publishPendingEvents();

		verify(publisher, times(6)).publishNext();
	}

	@Test
	void stopsWhenNothingIsDue() {
		when(publisher.publishNext()).thenReturn(PublishResult.PUBLISHED, PublishResult.NONE);

		job.publishPendingEvents();

		verify(publisher, times(2)).publishNext();
	}

	@Test
	void stopsOnUnexpectedException() {
		when(publisher.publishNext()).thenThrow(new IllegalStateException("db down"));

		job.publishPendingEvents();

		verify(publisher, times(1)).publishNext();
	}

	@Test
	void respectsBatchSize() {
		when(publisher.publishNext()).thenReturn(PublishResult.PUBLISHED);

		job.publishPendingEvents();

		verify(publisher, times(10)).publishNext();
	}
}
