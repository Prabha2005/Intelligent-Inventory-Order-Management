package com.prabha.inventory.product.dto;

import java.util.Map;

public class ApiErrorResponse {

	private final String message;
	private final Map<String, String> fieldErrors;

	public ApiErrorResponse(String message) {
		this(message, Map.of());
	}

	public ApiErrorResponse(String message, Map<String, String> fieldErrors) {
		this.message = message;
		this.fieldErrors = fieldErrors;
	}

	public String getMessage() {
		return message;
	}

	public Map<String, String> getFieldErrors() {
		return fieldErrors;
	}
}
