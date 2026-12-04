package com.prabha.inventory.payment.dto;

import java.util.Map;

public class PaymentErrorResponse {

	private final String message;
	private final Map<String, String> fieldErrors;

	public PaymentErrorResponse(String message) {
		this(message, Map.of());
	}

	public PaymentErrorResponse(String message, Map<String, String> fieldErrors) {
		this.message = message;
		this.fieldErrors = Map.copyOf(fieldErrors);
	}

	public String getMessage() {
		return message;
	}

	public Map<String, String> getFieldErrors() {
		return fieldErrors;
	}
}
