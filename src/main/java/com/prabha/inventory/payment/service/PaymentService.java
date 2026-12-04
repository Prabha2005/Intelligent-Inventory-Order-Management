package com.prabha.inventory.payment.service;

import com.prabha.inventory.order.entity.Order;
import com.prabha.inventory.order.entity.OrderStatus;
import com.prabha.inventory.order.service.OrderService;
import com.prabha.inventory.payment.dto.PaymentResponse;
import com.prabha.inventory.payment.dto.ProcessPaymentRequest;
import com.prabha.inventory.payment.entity.Payment;
import com.prabha.inventory.payment.entity.PaymentStatus;
import com.prabha.inventory.payment.repository.PaymentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaymentService {

	private final PaymentRepository paymentRepository;
	private final OrderService orderService;

	public PaymentService(PaymentRepository paymentRepository, OrderService orderService) {
		this.paymentRepository = paymentRepository;
		this.orderService = orderService;
	}

	@Transactional
	public ProcessingResult processPayment(
			Long orderId,
			String idempotencyKey,
			ProcessPaymentRequest request) {
		validateRequest(orderId, idempotencyKey, request);

		Order order = orderService.lockOrderForPayment(orderId);
		return paymentRepository.findByIdempotencyKey(idempotencyKey)
				.map(existing -> replayOrReject(existing, orderId, request.getSimulatedOutcome()))
				.orElseGet(() -> createPayment(order, idempotencyKey, request.getSimulatedOutcome()));
	}

	@Transactional(readOnly = true)
	public PaymentResponse getPayment(Long paymentId) {
		if (paymentId == null || paymentId <= 0) {
			throw new IllegalArgumentException("Payment ID must be greater than zero.");
		}
		Payment payment = paymentRepository.findById(paymentId)
				.orElseThrow(() -> new PaymentNotFoundException(paymentId));
		return toResponse(payment);
	}

	private ProcessingResult replayOrReject(Payment existing, Long orderId, PaymentStatus requestedOutcome) {
		if (!existing.getOrder().getId().equals(orderId)) {
			throw new PaymentConflictException("Idempotency key has already been used for another order.");
		}
		if (existing.getStatus() != requestedOutcome) {
			throw new PaymentConflictException("Idempotency key was already used with a different simulated outcome.");
		}
		return new ProcessingResult(toResponse(existing), false);
	}

	private ProcessingResult createPayment(Order order, String idempotencyKey, PaymentStatus outcome) {
		if (paymentRepository.findByOrder_Id(order.getId()).isPresent()) {
			throw new PaymentConflictException("A payment has already been processed for this order.");
		}
		if (order.getStatus() != OrderStatus.PENDING) {
			throw new PaymentConflictException("Payments can only be processed for pending orders.");
		}

		Payment payment = paymentRepository.saveAndFlush(
				new Payment(order, order.getTotalAmount(), outcome, idempotencyKey));
		if (outcome == PaymentStatus.SUCCESS) {
			orderService.confirmOrderAfterSuccessfulPayment(order.getId());
		} else {
			orderService.cancelOrderAfterPaymentFailure(order.getId());
		}
		return new ProcessingResult(toResponse(payment), true);
	}

	private void validateRequest(Long orderId, String idempotencyKey, ProcessPaymentRequest request) {
		if (orderId == null || orderId <= 0) {
			throw new IllegalArgumentException("Order ID must be greater than zero.");
		}
		if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 100) {
			throw new IllegalArgumentException("Idempotency-Key must contain between 1 and 100 characters.");
		}
		if (request == null || request.getSimulatedOutcome() == null) {
			throw new IllegalArgumentException("Simulated outcome is required.");
		}
	}

	private PaymentResponse toResponse(Payment payment) {
		return new PaymentResponse(
				payment.getId(),
				payment.getOrder().getId(),
				payment.getAmount(),
				payment.getStatus(),
				payment.getCreatedAt(),
				payment.getProcessedAt());
	}

	public record ProcessingResult(PaymentResponse payment, boolean created) {
	}
}
