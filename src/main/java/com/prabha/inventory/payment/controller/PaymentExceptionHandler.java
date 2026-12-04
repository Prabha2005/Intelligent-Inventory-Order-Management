package com.prabha.inventory.payment.controller;

import com.prabha.inventory.inventory.service.InventoryNotFoundException;
import com.prabha.inventory.order.service.InvalidOrderStateException;
import com.prabha.inventory.order.service.OrderNotFoundException;
import com.prabha.inventory.payment.dto.PaymentErrorResponse;
import com.prabha.inventory.payment.service.PaymentConflictException;
import com.prabha.inventory.payment.service.PaymentNotFoundException;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = PaymentController.class)
public class PaymentExceptionHandler {

	private static final Set<String> PAYMENT_UNIQUE_CONSTRAINTS =
			Set.of("uk_payment_order_id", "uk_payment_idempotency_key");

	@ExceptionHandler({
			PaymentNotFoundException.class,
			OrderNotFoundException.class,
			InventoryNotFoundException.class
	})
	public ResponseEntity<PaymentErrorResponse> handleNotFound(RuntimeException exception) {
		return ResponseEntity.status(HttpStatus.NOT_FOUND)
				.body(new PaymentErrorResponse(exception.getMessage()));
	}

	@ExceptionHandler({PaymentConflictException.class, InvalidOrderStateException.class})
	public ResponseEntity<PaymentErrorResponse> handleConflict(RuntimeException exception) {
		return ResponseEntity.status(HttpStatus.CONFLICT)
				.body(new PaymentErrorResponse(exception.getMessage()));
	}

	@ExceptionHandler({
			IllegalArgumentException.class,
			MissingRequestHeaderException.class,
			HttpMessageNotReadableException.class
	})
	public ResponseEntity<PaymentErrorResponse> handleInvalidRequest(Exception exception) {
		return ResponseEntity.badRequest().body(new PaymentErrorResponse("Invalid payment request."));
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<PaymentErrorResponse> handleValidationFailure(MethodArgumentNotValidException exception) {
		Map<String, String> fieldErrors = new LinkedHashMap<>();
		for (FieldError fieldError : exception.getBindingResult().getFieldErrors()) {
			fieldErrors.putIfAbsent(fieldError.getField(), fieldError.getDefaultMessage());
		}
		return ResponseEntity.badRequest()
				.body(new PaymentErrorResponse("Validation failed", fieldErrors));
	}

	@ExceptionHandler(DataIntegrityViolationException.class)
	public ResponseEntity<PaymentErrorResponse> handleDataIntegrityViolation(
			DataIntegrityViolationException exception) {
		if (isPaymentUniqueConstraintViolation(exception)) {
			return ResponseEntity.status(HttpStatus.CONFLICT)
					.body(new PaymentErrorResponse("Payment or idempotency key already exists."));
		}
		return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
				.body(new PaymentErrorResponse("A database integrity error occurred."));
	}

	private boolean isPaymentUniqueConstraintViolation(DataIntegrityViolationException exception) {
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
					for (String expectedName : PAYMENT_UNIQUE_CONSTRAINTS) {
						if (normalizedName.equals(expectedName)
								|| normalizedName.matches(expectedName + "_index(_\\d+)?")) {
							return true;
						}
					}
				}
			}
			cause = cause.getCause();
		}
		return false;
	}
}
