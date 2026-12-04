package com.prabha.inventory.payment;

import com.prabha.inventory.inventory.entity.Inventory;
import com.prabha.inventory.inventory.entity.InventoryTransaction;
import com.prabha.inventory.inventory.entity.InventoryTransactionType;
import com.prabha.inventory.inventory.repository.InventoryRepository;
import com.prabha.inventory.inventory.repository.InventoryTransactionRepository;
import com.prabha.inventory.inventory.service.InventoryNotFoundException;
import com.prabha.inventory.order.dto.CreateOrderItemRequest;
import com.prabha.inventory.order.dto.CreateOrderRequest;
import com.prabha.inventory.order.dto.OrderResponse;
import com.prabha.inventory.order.entity.OrderStatus;
import com.prabha.inventory.order.repository.OrderRepository;
import com.prabha.inventory.order.service.OrderService;
import com.prabha.inventory.payment.dto.ProcessPaymentRequest;
import com.prabha.inventory.payment.entity.Payment;
import com.prabha.inventory.payment.entity.PaymentStatus;
import com.prabha.inventory.payment.repository.PaymentRepository;
import com.prabha.inventory.payment.service.PaymentConflictException;
import com.prabha.inventory.payment.service.PaymentService;
import com.prabha.inventory.product.entity.Product;
import com.prabha.inventory.product.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.ANY)
class PaymentControllerIntegrationTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ProductRepository productRepository;

	@Autowired
	private InventoryRepository inventoryRepository;

	@Autowired
	private InventoryTransactionRepository inventoryTransactionRepository;

	@Autowired
	private OrderRepository orderRepository;

	@Autowired
	private PaymentRepository paymentRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private OrderService orderService;

	@Autowired
	private PaymentService paymentService;

	@BeforeEach
	void clearPaymentsOrdersInventoryAndProducts() {
		paymentRepository.deleteAll();
		orderRepository.deleteAll();
		jdbcTemplate.update("DELETE FROM inventory_transactions");
		inventoryRepository.deleteAll();
		productRepository.deleteAll();
	}

	@Test
	void successfulPaymentConfirmsOrderAndKeepsStockReserved() throws Exception {
		OrderResponse order = createOrder("SKU-PAY-101", "12.50", 5, 2);

		mockMvc.perform(post("/api/orders/{orderId}/payments", order.getId())
						.header("Idempotency-Key", "success-101")
						.contentType(MediaType.APPLICATION_JSON)
						.content(paymentJson("SUCCESS")))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.orderId").value(order.getId()))
				.andExpect(jsonPath("$.amount").value(25.0))
				.andExpect(jsonPath("$.status").value("SUCCESS"));

		assertEquals(OrderStatus.CONFIRMED, orderService.getOrder(order.getId()).getStatus());
		assertEquals(3, inventoryRepository.findByProduct_Id(order.getItems().get(0).getProductId())
				.orElseThrow().getQuantity());
		assertEquals(1, paymentRepository.count());
		assertEquals(0, releaseAuditsFor(order.getItems().get(0).getProductId()).size());
	}

	@Test
	void failedPaymentCancelsOrderRestoresStockAndSameRequestReplays() throws Exception {
		OrderResponse order = createOrder("SKU-PAY-102", "8.00", 7, 4);
		Long productId = order.getItems().get(0).getProductId();

		mockMvc.perform(post("/api/orders/{orderId}/payments", order.getId())
						.header("Idempotency-Key", "failure-102")
						.contentType(MediaType.APPLICATION_JSON)
						.content(paymentJson("FAILURE")))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("FAILURE"));
		Long paymentId = paymentRepository.findByOrder_Id(order.getId()).orElseThrow().getId();

		mockMvc.perform(post("/api/orders/{orderId}/payments", order.getId())
						.header("Idempotency-Key", "failure-102")
						.contentType(MediaType.APPLICATION_JSON)
						.content(paymentJson("FAILURE")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(paymentId));

		assertEquals(OrderStatus.CANCELLED, orderService.getOrder(order.getId()).getStatus());
		assertEquals(7, inventoryRepository.findByProduct_Id(productId).orElseThrow().getQuantity());
		assertEquals(1, paymentRepository.count());
		assertReleaseAudit(productId, order.getId(), 3, 7, "PAYMENT_FAILED");
	}

	@Test
	void rejectsSameIdempotencyKeyWithDifferentOutcome() throws Exception {
		OrderResponse order = createOrder("SKU-PAY-103", "10.00", 3, 1);
		mockMvc.perform(post("/api/orders/{orderId}/payments", order.getId())
						.header("Idempotency-Key", "outcome-103")
						.contentType(MediaType.APPLICATION_JSON)
						.content(paymentJson("SUCCESS")))
				.andExpect(status().isCreated());

		mockMvc.perform(post("/api/orders/{orderId}/payments", order.getId())
						.header("Idempotency-Key", "outcome-103")
						.contentType(MediaType.APPLICATION_JSON)
						.content(paymentJson("FAILURE")))
				.andExpect(status().isConflict());

		assertEquals(1, paymentRepository.count());
		assertEquals(OrderStatus.CONFIRMED, orderService.getOrder(order.getId()).getStatus());
	}

	@Test
	void rejectsDifferentIdempotencyKeyForAnOrderWithPayment() throws Exception {
		OrderResponse order = createOrder("SKU-PAY-104", "10.00", 3, 1);
		process(order.getId(), "first-104", PaymentStatus.SUCCESS);

		mockMvc.perform(post("/api/orders/{orderId}/payments", order.getId())
						.header("Idempotency-Key", "second-104")
						.contentType(MediaType.APPLICATION_JSON)
						.content(paymentJson("SUCCESS")))
				.andExpect(status().isConflict());

		assertEquals(1, paymentRepository.count());
	}

	@Test
	void rejectsPaymentsForCancelledAndConfirmedOrders() throws Exception {
		OrderResponse cancelledOrder = createOrder("SKU-PAY-105", "10.00", 3, 1);
		mockMvc.perform(post("/api/orders/{id}/cancel", cancelledOrder.getId()))
				.andExpect(status().isOk());
		mockMvc.perform(post("/api/orders/{orderId}/payments", cancelledOrder.getId())
						.header("Idempotency-Key", "cancelled-105")
						.contentType(MediaType.APPLICATION_JSON)
						.content(paymentJson("SUCCESS")))
				.andExpect(status().isConflict());

		OrderResponse confirmedOrder = createOrder("SKU-PAY-106", "10.00", 3, 1);
		process(confirmedOrder.getId(), "confirmed-106", PaymentStatus.SUCCESS);
		mockMvc.perform(post("/api/orders/{orderId}/payments", confirmedOrder.getId())
						.header("Idempotency-Key", "confirmed-106-new")
						.contentType(MediaType.APPLICATION_JSON)
						.content(paymentJson("SUCCESS")))
				.andExpect(status().isConflict());

		assertEquals(1, paymentRepository.count());
	}

	@Test
	void rollsBackPaymentOrderAndEarlierStockReleaseWhenCancellationFails() {
		Product first = saveProduct("SKU-PAY-107-A", "10.00");
		Product second = saveProduct("SKU-PAY-107-B", "5.00");
		saveInventory(first, 5);
		Inventory secondInventory = saveInventory(second, 5);
		OrderResponse order = orderService.createOrder(orderRequest(
				orderItem(first.getId(), 2),
				orderItem(second.getId(), 2)));
		inventoryRepository.delete(secondInventory);
		inventoryRepository.flush();

		ProcessPaymentRequest request = paymentRequest(PaymentStatus.FAILURE);
		assertThrows(InventoryNotFoundException.class,
				() -> paymentService.processPayment(order.getId(), "rollback-107", request));

		assertEquals(0, paymentRepository.count());
		assertEquals(OrderStatus.PENDING, orderService.getOrder(order.getId()).getStatus());
		assertEquals(3, inventoryRepository.findByProduct_Id(first.getId()).orElseThrow().getQuantity());
		assertFalse(inventoryRepository.findByProduct_Id(second.getId()).isPresent());
		assertEquals(0, releaseAuditsFor(first.getId()).size());
	}

	@Test
	void retrievesPaymentAndReturnsNotFoundForUnknownPayment() throws Exception {
		OrderResponse order = createOrder("SKU-PAY-108", "10.00", 3, 1);
		process(order.getId(), "retrieve-108", PaymentStatus.SUCCESS);
		Payment payment = paymentRepository.findByOrder_Id(order.getId()).orElseThrow();

		mockMvc.perform(get("/api/payments/{paymentId}", payment.getId()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(payment.getId()))
				.andExpect(jsonPath("$.orderId").value(order.getId()));

		mockMvc.perform(get("/api/payments/{paymentId}", 999999L))
				.andExpect(status().isNotFound());
	}

	@Test
	void rejectsMissingIdempotencyKeyAndInvalidOutcome() throws Exception {
		OrderResponse order = createOrder("SKU-PAY-109", "10.00", 3, 1);

		mockMvc.perform(post("/api/orders/{orderId}/payments", order.getId())
						.contentType(MediaType.APPLICATION_JSON)
						.content(paymentJson("SUCCESS")))
				.andExpect(status().isBadRequest());

		mockMvc.perform(post("/api/orders/{orderId}/payments", order.getId())
						.header("Idempotency-Key", "invalid-109")
						.contentType(MediaType.APPLICATION_JSON)
						.content(paymentJson("UNKNOWN")))
				.andExpect(status().isBadRequest());

		assertEquals(0, paymentRepository.count());
	}

	@Test
	void concurrentSameKeyRequestsCreateOnePaymentAndReplayTheResult() throws Exception {
		OrderResponse order = createOrder("SKU-PAY-110", "10.00", 3, 1);
		CountDownLatch ready = new CountDownLatch(2);
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);

		try {
			Future<PaymentService.ProcessingResult> first = executor.submit(
					() -> attemptPaymentAtStartGate(order.getId(), "concurrent-110", PaymentStatus.SUCCESS, ready, start));
			Future<PaymentService.ProcessingResult> second = executor.submit(
					() -> attemptPaymentAtStartGate(order.getId(), "concurrent-110", PaymentStatus.SUCCESS, ready, start));
			assertTrue(ready.await(10, TimeUnit.SECONDS), "Both payment attempts should be ready");
			start.countDown();

			PaymentService.ProcessingResult firstResult = first.get(20, TimeUnit.SECONDS);
			PaymentService.ProcessingResult secondResult = second.get(20, TimeUnit.SECONDS);
			assertEquals(firstResult.payment().getId(), secondResult.payment().getId());
			assertTrue(firstResult.created() ^ secondResult.created());
		} finally {
			start.countDown();
			executor.shutdownNow();
			assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS), "Payment attempts should finish");
		}

		assertEquals(1, paymentRepository.count());
		assertEquals(OrderStatus.CONFIRMED, orderService.getOrder(order.getId()).getStatus());
	}

	@Test
	void concurrentDifferentKeysAllowOnlyOnePaymentAndOneStockOutcome() throws Exception {
		OrderResponse order = createOrder("SKU-PAY-111", "10.00", 3, 1);
		CountDownLatch ready = new CountDownLatch(2);
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);

		try {
			Future<Boolean> first = executor.submit(() -> attemptDistinctKeyAtStartGate(
					order.getId(), "concurrent-111-a", PaymentStatus.SUCCESS, ready, start));
			Future<Boolean> second = executor.submit(() -> attemptDistinctKeyAtStartGate(
					order.getId(), "concurrent-111-b", PaymentStatus.FAILURE, ready, start));
			assertTrue(ready.await(10, TimeUnit.SECONDS), "Both payment attempts should be ready");
			start.countDown();

			assertEquals(1, (first.get(20, TimeUnit.SECONDS) ? 1 : 0)
					+ (second.get(20, TimeUnit.SECONDS) ? 1 : 0));
		} finally {
			start.countDown();
			executor.shutdownNow();
			assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS), "Payment attempts should finish");
		}

		Payment payment = paymentRepository.findByOrder_Id(order.getId()).orElseThrow();
		assertEquals(1, paymentRepository.count());
		if (payment.getStatus() == PaymentStatus.SUCCESS) {
			assertEquals(OrderStatus.CONFIRMED, orderService.getOrder(order.getId()).getStatus());
			assertEquals(2, inventoryRepository.findByProduct_Id(order.getItems().get(0).getProductId())
					.orElseThrow().getQuantity());
			assertEquals(0, releaseAuditsFor(order.getItems().get(0).getProductId()).size());
		} else {
			assertEquals(OrderStatus.CANCELLED, orderService.getOrder(order.getId()).getStatus());
			assertEquals(3, inventoryRepository.findByProduct_Id(order.getItems().get(0).getProductId())
					.orElseThrow().getQuantity());
			assertReleaseAudit(
					order.getItems().get(0).getProductId(),
					order.getId(),
					2,
					3,
					"PAYMENT_FAILED");
		}
	}

	private void assertReleaseAudit(
			Long productId,
			Long orderId,
			int quantityBefore,
			int quantityAfter,
			String reason) {
		List<InventoryTransaction> releaseAudits = releaseAuditsFor(productId);
		assertEquals(1, releaseAudits.size());

		InventoryTransaction transaction = releaseAudits.get(0);
		assertEquals(InventoryTransactionType.STOCK_RELEASED, transaction.getTransactionType());
		assertEquals(quantityBefore, transaction.getQuantityBefore());
		assertEquals(quantityAfter, transaction.getQuantityAfter());
		assertEquals(quantityAfter - quantityBefore, transaction.getQuantityChanged());
		assertEquals("ORDER", transaction.getReferenceType());
		assertEquals(orderId, transaction.getReferenceId());
		assertEquals(reason, transaction.getReason());
	}

	private List<InventoryTransaction> releaseAuditsFor(Long productId) {
		return inventoryTransactionRepository.findAllByProduct_IdOrderByCreatedAtDescIdDesc(productId).stream()
				.filter(transaction -> transaction.getTransactionType() == InventoryTransactionType.STOCK_RELEASED)
				.toList();
	}

	private PaymentService.ProcessingResult process(Long orderId, String idempotencyKey, PaymentStatus outcome) {
		return paymentService.processPayment(orderId, idempotencyKey, paymentRequest(outcome));
	}

	private PaymentService.ProcessingResult attemptPaymentAtStartGate(
			Long orderId,
			String idempotencyKey,
			PaymentStatus outcome,
			CountDownLatch ready,
			CountDownLatch start) throws InterruptedException {
		ready.countDown();
		if (!start.await(10, TimeUnit.SECONDS)) {
			throw new IllegalStateException("Concurrent payment start was not released");
		}
		return process(orderId, idempotencyKey, outcome);
	}

	private boolean attemptDistinctKeyAtStartGate(
			Long orderId,
			String idempotencyKey,
			PaymentStatus outcome,
			CountDownLatch ready,
			CountDownLatch start) throws InterruptedException {
		try {
			attemptPaymentAtStartGate(orderId, idempotencyKey, outcome, ready, start);
			return true;
		} catch (PaymentConflictException exception) {
			return false;
		}
	}

	private OrderResponse createOrder(String sku, String price, int stock, int orderQuantity) {
		Product product = saveProduct(sku, price);
		saveInventory(product, stock);
		return orderService.createOrder(orderRequest(orderItem(product.getId(), orderQuantity)));
	}

	private Product saveProduct(String sku, String price) {
		Product product = new Product();
		product.setSku(sku);
		product.setName("Test product " + sku);
		product.setPrice(new BigDecimal(price));
		product.setActive(true);
		return productRepository.saveAndFlush(product);
	}

	private Inventory saveInventory(Product product, int quantity) {
		Inventory inventory = new Inventory();
		inventory.setProduct(product);
		inventory.setQuantity(quantity);
		return inventoryRepository.saveAndFlush(inventory);
	}

	private CreateOrderRequest orderRequest(CreateOrderItemRequest... items) {
		CreateOrderRequest request = new CreateOrderRequest();
		request.setItems(List.of(items));
		return request;
	}

	private CreateOrderItemRequest orderItem(Long productId, int quantity) {
		CreateOrderItemRequest item = new CreateOrderItemRequest();
		item.setProductId(productId);
		item.setQuantity(quantity);
		return item;
	}

	private ProcessPaymentRequest paymentRequest(PaymentStatus outcome) {
		ProcessPaymentRequest request = new ProcessPaymentRequest();
		request.setSimulatedOutcome(outcome);
		return request;
	}

	private String paymentJson(String outcome) {
		return "{\"simulatedOutcome\":\"" + outcome + "\"}";
	}
}
