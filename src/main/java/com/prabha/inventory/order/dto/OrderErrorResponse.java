package com.prabha.inventory.order.dto;

import java.util.Map;

public class OrderErrorResponse {

	private final String message;
	private final Map<String, String> fieldErrors;

	public OrderErrorResponse(String message) {
		this(message, Map.of());
	}

	public OrderErrorResponse(String message, Map<String, String> fieldErrors) {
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
