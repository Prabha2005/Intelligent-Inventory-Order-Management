package com.prabha.inventory.order.service;

import com.prabha.inventory.inventory.service.InventoryService;
import com.prabha.inventory.order.dto.CreateOrderItemRequest;
import com.prabha.inventory.order.dto.CreateOrderRequest;
import com.prabha.inventory.order.dto.OrderItemResponse;
import com.prabha.inventory.order.dto.OrderResponse;
import com.prabha.inventory.order.entity.Order;
import com.prabha.inventory.order.entity.OrderItem;
import com.prabha.inventory.order.entity.OrderStatus;
import com.prabha.inventory.order.repository.OrderRepository;
import com.prabha.inventory.product.entity.Product;
import com.prabha.inventory.product.repository.ProductRepository;
import com.prabha.inventory.product.service.ProductNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class OrderService {

	private final OrderRepository orderRepository;
	private final ProductRepository productRepository;
	private final InventoryService inventoryService;

	public OrderService(
			OrderRepository orderRepository,
			ProductRepository productRepository,
			InventoryService inventoryService) {
		this.orderRepository = orderRepository;
		this.productRepository = productRepository;
		this.inventoryService = inventoryService;
	}

	@Transactional
	public OrderResponse createOrder(CreateOrderRequest request) {
		validateRequest(request);
		Map<Long, Product> productsById = loadActiveProducts(request.getItems());

		BigDecimal totalAmount = BigDecimal.ZERO;
		for (CreateOrderItemRequest item : request.getItems()) {
			Product product = productsById.get(item.getProductId());
			BigDecimal unitPrice = product.getPrice();
			totalAmount = totalAmount.add(unitPrice.multiply(BigDecimal.valueOf(item.getQuantity())));
		}

		Order order = new Order(totalAmount);
		for (CreateOrderItemRequest item : request.getItems()) {
			Product product = productsById.get(item.getProductId());
			order.addItem(new OrderItem(product, item.getQuantity(), product.getPrice()));
		}
		Order savedOrder = orderRepository.saveAndFlush(order);

		for (CreateOrderItemRequest item : request.getItems().stream()
				.sorted(Comparator.comparing(CreateOrderItemRequest::getProductId))
				.toList()) {
			if (!inventoryService.reserveStock(item.getProductId(), item.getQuantity(), savedOrder.getId())) {
				throw new InsufficientStockException(item.getProductId(), item.getQuantity());
			}
		}

		return toResponse(savedOrder);
	}

	@Transactional(readOnly = true)
	public OrderResponse getOrder(Long orderId) {
		Order order = orderRepository.findWithItemsById(orderId)
				.orElseThrow(() -> new OrderNotFoundException(orderId));
		return toResponse(order);
	}

	@Transactional(readOnly = true)
	public List<OrderResponse> getAllOrders() {
		return orderRepository.findAll()
				.stream()
				.map(this::toResponse)
				.toList();
	}

	@Transactional
	public Order lockOrderForPayment(Long orderId) {
		return findOrderForUpdate(orderId);
	}

	@Transactional
	public OrderResponse confirmOrderAfterSuccessfulPayment(Long orderId) {
		Order order = findOrderForUpdate(orderId);
		if (order.getStatus() != OrderStatus.PENDING) {
			throw new InvalidOrderStateException(orderId, order.getStatus(), "confirm");
		}
		order.confirm();
		return toResponse(order);
	}

	@Transactional
	public OrderResponse cancelOrder(Long orderId) {
		return cancelPendingOrder(orderId, "ORDER_CANCELLED");
	}

	@Transactional
	public OrderResponse cancelOrderAfterPaymentFailure(Long orderId) {
		return cancelPendingOrder(orderId, "PAYMENT_FAILED");
	}

	private OrderResponse cancelPendingOrder(Long orderId, String releaseReason) {
		Order order = findOrderForUpdate(orderId);
		if (order.getStatus() == OrderStatus.CANCELLED) {
			return toResponse(order);
		}
		if (order.getStatus() != OrderStatus.PENDING) {
			throw new InvalidOrderStateException(orderId, order.getStatus(), "cancel");
		}

		for (OrderItem item : order.getItems().stream()
				.sorted(Comparator.comparing(orderItem -> orderItem.getProduct().getId()))
				.toList()) {
			inventoryService.releaseStock(
					item.getProduct().getId(),
					item.getQuantity(),
					order.getId(),
					releaseReason);
		}
		order.cancel();
		return toResponse(order);
	}

	private void validateRequest(CreateOrderRequest request) {
		if (request == null || request.getItems() == null || request.getItems().isEmpty()) {
			throw new IllegalArgumentException("An order must contain at least one item.");
		}

		Set<Long> productIds = new HashSet<>();
		for (CreateOrderItemRequest item : request.getItems()) {
			if (item == null || item.getProductId() == null || item.getProductId() <= 0
					|| item.getQuantity() == null || item.getQuantity() <= 0) {
				throw new IllegalArgumentException("Each order item requires a positive product ID and quantity.");
			}
			if (!productIds.add(item.getProductId())) {
				throw new DuplicateOrderProductException(item.getProductId());
			}
		}
	}

	private Map<Long, Product> loadActiveProducts(List<CreateOrderItemRequest> items) {
		Map<Long, Product> productsById = new HashMap<>();
		for (CreateOrderItemRequest item : items) {
			Product product = productRepository.findById(item.getProductId())
					.orElseThrow(() -> new ProductNotFoundException(item.getProductId()));
			if (!Boolean.TRUE.equals(product.getActive())) {
				throw new InactiveProductException(product.getId());
			}
			productsById.put(product.getId(), product);
		}
		return productsById;
	}

	private Order findOrderForUpdate(Long orderId) {
		return orderRepository.findByIdForUpdate(orderId)
				.orElseThrow(() -> new OrderNotFoundException(orderId));
	}

	private OrderResponse toResponse(Order order) {
		List<OrderItemResponse> items = order.getItems().stream()
				.map(item -> new OrderItemResponse(
						item.getProduct().getId(),
						item.getQuantity(),
						item.getUnitPrice(),
						item.getUnitPrice().multiply(BigDecimal.valueOf(item.getQuantity()))))
				.toList();

		return new OrderResponse(
				order.getId(),
				order.getStatus(),
				order.getTotalAmount(),
				order.getCreatedAt(),
				order.getUpdatedAt(),
				items);
	}
}
