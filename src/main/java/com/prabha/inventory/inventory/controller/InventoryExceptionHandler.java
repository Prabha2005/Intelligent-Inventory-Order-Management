package com.prabha.inventory.inventory.controller;

import com.prabha.inventory.inventory.dto.InventoryErrorResponse;
import com.prabha.inventory.inventory.service.InventoryAlreadyExistsException;
import com.prabha.inventory.inventory.service.InventoryNotFoundException;
import com.prabha.inventory.inventory.service.InventoryProductNotFoundException;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = InventoryController.class)
public class InventoryExceptionHandler {

	private static final String PRODUCT_ID_UNIQUE_CONSTRAINT = "uk_inventory_product_id";

	@ExceptionHandler(InventoryProductNotFoundException.class)
	public ResponseEntity<InventoryErrorResponse> handleProductNotFound(
			InventoryProductNotFoundException exception) {
		return ResponseEntity.status(HttpStatus.NOT_FOUND)
				.body(new InventoryErrorResponse(exception.getMessage()));
	}

	@ExceptionHandler(InventoryNotFoundException.class)
	public ResponseEntity<InventoryErrorResponse> handleInventoryNotFound(InventoryNotFoundException exception) {
		return ResponseEntity.status(HttpStatus.NOT_FOUND)
				.body(new InventoryErrorResponse(exception.getMessage()));
	}

	@ExceptionHandler(InventoryAlreadyExistsException.class)
	public ResponseEntity<InventoryErrorResponse> handleInventoryAlreadyExists(
			InventoryAlreadyExistsException exception) {
		return ResponseEntity.status(HttpStatus.CONFLICT)
				.body(new InventoryErrorResponse(exception.getMessage()));
	}

	@ExceptionHandler(DataIntegrityViolationException.class)
	public ResponseEntity<InventoryErrorResponse> handleDataIntegrityViolation(
			DataIntegrityViolationException exception) {
		if (isProductIdUniqueConstraintViolation(exception)) {
			return ResponseEntity.status(HttpStatus.CONFLICT)
					.body(new InventoryErrorResponse("Inventory already exists for this product."));
		}

		return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
				.body(new InventoryErrorResponse("A database integrity error occurred."));
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<InventoryErrorResponse> handleValidationFailure(MethodArgumentNotValidException exception) {
		Map<String, String> fieldErrors = new LinkedHashMap<>();
		for (FieldError fieldError : exception.getBindingResult().getFieldErrors()) {
			fieldErrors.putIfAbsent(fieldError.getField(), fieldError.getDefaultMessage());
		}

		return ResponseEntity.badRequest()
				.body(new InventoryErrorResponse("Validation failed", fieldErrors));
	}

	private boolean isProductIdUniqueConstraintViolation(DataIntegrityViolationException exception) {
		Throwable cause = exception;
		while (cause != null) {
			if (cause instanceof ConstraintViolationException constraintViolation) {
				String constraintName = constraintViolation.getConstraintName();
				if (constraintName != null) {
					String normalizedName = constraintName.toLowerCase(Locale.ROOT);
					int schemaSeparator = normalizedName.lastIndexOf('.');
					if (schemaSeparator >= 0) {
						normalizedName = normalizedName.substring(schemaSeparator + 1);
					}
					if (normalizedName.equals(PRODUCT_ID_UNIQUE_CONSTRAINT)
							|| normalizedName.matches(PRODUCT_ID_UNIQUE_CONSTRAINT + "_index(_\\d+)?")) {
						return true;
					}
				}
			}
			cause = cause.getCause();
		}
		return false;
	}
}
