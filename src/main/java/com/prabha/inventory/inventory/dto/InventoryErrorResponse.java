package com.prabha.inventory.inventory.dto;

import java.util.Map;

public class InventoryErrorResponse {

	private final String message;
	private final Map<String, String> fieldErrors;

	public InventoryErrorResponse(String message) {
		this(message, Map.of());
	}

	public InventoryErrorResponse(String message, Map<String, String> fieldErrors) {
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
