package com.copilot.order.service;

import com.copilot.order.model.Order;
import com.copilot.order.repository.OrderRepository;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class OrderOrchestratorService {
    private final OrderRepository orderRepository;
    private final RestClient restClient;

    public OrderOrchestratorService(OrderRepository orderRepository, RestClient.Builder restClientBuilder) {
        this.orderRepository = orderRepository;
        this.restClient = restClientBuilder.build();
    }

    public List<Order> getAllOrders() {
        return orderRepository.findAllByOrderByCreatedAtDesc();
    }

    public Order getByOrderNumber(String orderNumber) {
        return orderRepository.findByOrderNumber(orderNumber).orElse(null);
    }

    @CircuitBreaker(name = "orderDependencies", fallbackMethod = "placeOrderFallback")
    @Transactional
    @SuppressWarnings("unchecked")
    public Order placeOrder(String sku, int quantity) {
        Map<String, Object> product = restClient.get()
                .uri("http://product-service/api/products/{sku}", sku)
                .retrieve()
                .body(Map.class);

        if (product == null) {
            throw new IllegalArgumentException("Product not found: " + sku);
        }

        Map<String, Object> reserveResp = restClient.post()
                .uri("http://inventory-service/api/inventory/reserve?sku={sku}&quantity={qty}", sku, quantity)
                .retrieve()
                .body(Map.class);

        if (reserveResp == null || !Boolean.TRUE.equals(reserveResp.get("reserved"))) {
            throw new IllegalStateException("Insufficient stock for SKU: " + sku);
        }

        BigDecimal unitPrice = new BigDecimal(product.get("price").toString());
        Order order = new Order();
        order.setOrderNumber("ORD-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        order.setSku(sku);
        order.setProductName(product.get("name").toString());
        order.setQuantity(quantity);
        order.setTotalPrice(unitPrice.multiply(BigDecimal.valueOf(quantity)));
        order.setStatus("CONFIRMED");
        order.setCreatedAt(Instant.now());
        return orderRepository.save(order);
    }

    public Order placeOrderFallback(String sku, int quantity, Throwable ex) {
        Order failed = new Order();
        failed.setOrderNumber("FAILED-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase());
        failed.setSku(sku);
        failed.setProductName("Unavailable (" + ex.getMessage() + ")");
        failed.setQuantity(quantity);
        failed.setTotalPrice(BigDecimal.ZERO);
        failed.setStatus("FAILED");
        failed.setCreatedAt(Instant.now());
        return orderRepository.save(failed);
    }

    @Transactional
    public Order cancelOrder(String orderNumber) {
        Order order = orderRepository.findByOrderNumber(orderNumber)
                .orElseThrow(() -> new IllegalArgumentException("Order not found: " + orderNumber));

        if (!"CONFIRMED".equals(order.getStatus())) {
            return order;
        }

        restClient.post()
                .uri("http://inventory-service/api/inventory/release?sku={sku}&quantity={qty}",
                        order.getSku(), order.getQuantity())
                .retrieve()
                .toBodilessEntity();

        order.setStatus("CANCELLED");
        return orderRepository.save(order);
    }
}
