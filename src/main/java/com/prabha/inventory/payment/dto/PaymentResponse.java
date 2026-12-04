package com.prabha.inventory.payment.dto;

import com.prabha.inventory.payment.entity.PaymentStatus;

import java.math.BigDecimal;
import java.time.Instant;

public class PaymentResponse {

	private final Long id;
	private final Long orderId;
	private final BigDecimal amount;
	private final PaymentStatus status;
	private final Instant createdAt;
	private final Instant processedAt;

	public PaymentResponse(
			Long id,
			Long orderId,
			BigDecimal amount,
			PaymentStatus status,
			Instant createdAt,
			Instant processedAt) {
		this.id = id;
		this.orderId = orderId;
		this.amount = amount;
		this.status = status;
		this.createdAt = createdAt;
		this.processedAt = processedAt;
	}

	public Long getId() {
		return id;
	}

	public Long getOrderId() {
		return orderId;
	}

	public BigDecimal getAmount() {
		return amount;
	}

	public PaymentStatus getStatus() {
		return status;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getProcessedAt() {
		return processedAt;
	}
}
