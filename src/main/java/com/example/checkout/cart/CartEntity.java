package com.example.checkout.cart;

import java.time.Instant;
import java.util.UUID;

import com.example.checkout.persistence.UserEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "carts")
public class CartEntity {

	@Id
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	private UserEntity user;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private CartStatus status;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected CartEntity() {
	}

	public CartEntity(UUID id, UserEntity user, Instant now) {
		this.id = id;
		this.user = user;
		this.status = CartStatus.ACTIVE;
		this.createdAt = now;
		this.updatedAt = now;
	}

	public UUID getId() {
		return id;
	}

	public UserEntity getUser() {
		return user;
	}

	public CartStatus getStatus() {
		return status;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

	public void markSubmitted(Instant now) {
		status = CartStatus.SUBMITTED;
		updatedAt = now;
	}

	public void touch(Instant now) {
		updatedAt = now;
	}
}
