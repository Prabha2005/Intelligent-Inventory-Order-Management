package com.prabha.inventory.payment.controller;

import com.prabha.inventory.payment.dto.PaymentResponse;
import com.prabha.inventory.payment.dto.ProcessPaymentRequest;
import com.prabha.inventory.payment.service.PaymentService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PaymentController {

	private final PaymentService paymentService;

	public PaymentController(PaymentService paymentService) {
		this.paymentService = paymentService;
	}

	@PostMapping("/api/orders/{orderId}/payments")
	public ResponseEntity<PaymentResponse> processPayment(
			@PathVariable Long orderId,
			@RequestHeader("Idempotency-Key") String idempotencyKey,
			@Valid @RequestBody ProcessPaymentRequest request) {
		PaymentService.ProcessingResult result =
				paymentService.processPayment(orderId, idempotencyKey, request);
		HttpStatus status = result.created() ? HttpStatus.CREATED : HttpStatus.OK;
		return ResponseEntity.status(status).body(result.payment());
	}

	@GetMapping("/api/payments/{paymentId}")
	public PaymentResponse getPayment(@PathVariable Long paymentId) {
		return paymentService.getPayment(paymentId);
	}
}
