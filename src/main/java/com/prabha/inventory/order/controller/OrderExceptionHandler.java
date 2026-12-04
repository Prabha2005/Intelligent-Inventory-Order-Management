package com.prabha.inventory.order.controller;

import com.prabha.inventory.inventory.service.InventoryNotFoundException;
import com.prabha.inventory.order.dto.OrderErrorResponse;
import com.prabha.inventory.order.service.DuplicateOrderProductException;
import com.prabha.inventory.order.service.InactiveProductException;
import com.prabha.inventory.order.service.InsufficientStockException;
import com.prabha.inventory.order.service.InvalidOrderStateException;
import com.prabha.inventory.order.service.OrderNotFoundException;
import com.prabha.inventory.product.service.ProductNotFoundException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.LinkedHashMap;
import java.util.Map;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = OrderController.class)
public class OrderExceptionHandler {

	@ExceptionHandler({
			OrderNotFoundException.class,
			ProductNotFoundException.class,
			InventoryNotFoundException.class
	})
	public ResponseEntity<OrderErrorResponse> handleNotFound(RuntimeException exception) {
		return ResponseEntity.status(HttpStatus.NOT_FOUND)
				.body(new OrderErrorResponse(exception.getMessage()));
	}

	@ExceptionHandler({
			InsufficientStockException.class,
			InactiveProductException.class,
			InvalidOrderStateException.class
	})
	public ResponseEntity<OrderErrorResponse> handleConflict(RuntimeException exception) {
		return ResponseEntity.status(HttpStatus.CONFLICT)
				.body(new OrderErrorResponse(exception.getMessage()));
	}

	@ExceptionHandler(DuplicateOrderProductException.class)
	public ResponseEntity<OrderErrorResponse> handleDuplicateProduct(DuplicateOrderProductException exception) {
		return ResponseEntity.badRequest().body(new OrderErrorResponse(exception.getMessage()));
	}

	@ExceptionHandler(IllegalArgumentException.class)
	public ResponseEntity<OrderErrorResponse> handleInvalidRequest(IllegalArgumentException exception) {
		return ResponseEntity.badRequest().body(new OrderErrorResponse(exception.getMessage()));
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<OrderErrorResponse> handleValidationFailure(MethodArgumentNotValidException exception) {
		Map<String, String> fieldErrors = new LinkedHashMap<>();
		for (FieldError fieldError : exception.getBindingResult().getFieldErrors()) {
			fieldErrors.putIfAbsent(fieldError.getField(), fieldError.getDefaultMessage());
		}

		return ResponseEntity.badRequest()
				.body(new OrderErrorResponse("Validation failed", fieldErrors));
	}
}
