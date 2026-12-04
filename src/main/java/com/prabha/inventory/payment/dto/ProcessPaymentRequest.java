package com.prabha.inventory.payment.dto;

import com.prabha.inventory.payment.entity.PaymentStatus;
import jakarta.validation.constraints.NotNull;

public class ProcessPaymentRequest {

	@NotNull(message = "Simulated outcome is required")
	private PaymentStatus simulatedOutcome;

	public ProcessPaymentRequest() {
	}

	public PaymentStatus getSimulatedOutcome() {
		return simulatedOutcome;
	}

	public void setSimulatedOutcome(PaymentStatus simulatedOutcome) {
		this.simulatedOutcome = simulatedOutcome;
	}
}
