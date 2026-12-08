package com.example.checkout.checkout;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "outbox_events")
public class OutboxEventEntity {

	@Id
	@Column(name = "event_id")
	private UUID eventId;

	@Column(name = "event_type", nullable = false, length = 100)
	private String eventType;

	@Column(name = "schema_version", nullable = false)
	private int schemaVersion;

	@Column(name = "checkout_session_id", nullable = false)
	private UUID checkoutSessionId;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "payload", nullable = false, columnDefinition = "jsonb")
	private OrderRequested payload;

	@Column(name = "occurred_at", nullable = false)
	private Instant occurredAt;

	@Column(nullable = false, length = 20)
	private String status;

	@Column(name = "published_at")
	private Instant publishedAt;

	protected OutboxEventEntity() {
	}

	public OutboxEventEntity(UUID eventId, String eventType, int schemaVersion, UUID checkoutSessionId,
			OrderRequested payload, Instant occurredAt) {
		this.eventId = eventId;
		this.eventType = eventType;
		this.schemaVersion = schemaVersion;
		this.checkoutSessionId = checkoutSessionId;
		this.payload = payload;
		this.occurredAt = occurredAt;
		this.status = "PENDING";
	}

	public UUID getEventId() {
		return eventId;
	}

	public String getEventType() {
		return eventType;
	}

	public int getSchemaVersion() {
		return schemaVersion;
	}

	public UUID getCheckoutSessionId() {
		return checkoutSessionId;
	}

	public OrderRequested getPayload() {
		return payload;
	}

	public Instant getOccurredAt() {
		return occurredAt;
	}

	public String getStatus() {
		return status;
	}

	public Instant getPublishedAt() {
		return publishedAt;
	}

	public void markPublished(Instant publishedAt) {
		this.status = "PUBLISHED";
		this.publishedAt = publishedAt;
	}
}
