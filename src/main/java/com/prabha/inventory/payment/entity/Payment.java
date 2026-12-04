package com.prabha.inventory.payment.entity;

import com.prabha.inventory.order.entity.Order;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "payments", uniqueConstraints = {
		@UniqueConstraint(name = "uk_payment_order_id", columnNames = "order_id"),
		@UniqueConstraint(name = "uk_payment_idempotency_key", columnNames = "idempotency_key")
})
public class Payment {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@NotNull
	@OneToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "order_id", nullable = false)
	private Order order;

	@NotNull
	@Positive
	@Column(nullable = false, precision = 19, scale = 2)
	private BigDecimal amount;

	@NotNull
	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private PaymentStatus status;

	@NotNull
	@Column(name = "idempotency_key", nullable = false, length = 100)
	private String idempotencyKey;

	@Column(name = "failure_code", length = 50)
	private String failureCode;

	@NotNull
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@NotNull
	@Column(name = "processed_at", nullable = false, updatable = false)
	private Instant processedAt;

	protected Payment() {
	}

	public Payment(Order order, BigDecimal amount, PaymentStatus status, String idempotencyKey) {
		this.order = order;
		this.amount = amount;
		this.status = status;
		this.idempotencyKey = idempotencyKey;
		this.failureCode = status == PaymentStatus.FAILURE ? "SIMULATED_FAILURE" : null;
	}

	@PrePersist
	protected void setTimestamps() {
		Instant now = Instant.now();
		createdAt = now;
		processedAt = now;
	}

	public Long getId() {
		return id;
	}

	public Order getOrder() {
		return order;
	}

	public BigDecimal getAmount() {
		return amount;
	}

	public PaymentStatus getStatus() {
		return status;
	}

	public String getIdempotencyKey() {
		return idempotencyKey;
	}

	public String getFailureCode() {
		return failureCode;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getProcessedAt() {
		return processedAt;
	}
}
