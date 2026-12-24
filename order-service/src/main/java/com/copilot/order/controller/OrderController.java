package com.copilot.order.controller;

import com.copilot.order.model.Order;
import com.copilot.order.service.OrderOrchestratorService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/orders")
public class OrderController {
    private final OrderOrchestratorService orderService;

    public OrderController(OrderOrchestratorService orderService) {
        this.orderService = orderService;
    }

    public record CreateOrderRequest(String sku, int quantity) {}

    @GetMapping
    public List<Order> getAll() {
        return orderService.getAllOrders();
    }

    @GetMapping("/{orderNumber}")
    public ResponseEntity<Order> getByNumber(@PathVariable String orderNumber) {
        Order order = orderService.getByOrderNumber(orderNumber);
        return order != null ? ResponseEntity.ok(order) : ResponseEntity.notFound().build();
    }

    @PostMapping
    public Order create(@RequestBody CreateOrderRequest request) {
        return orderService.placeOrder(request.sku(), request.quantity());
    }

    @PostMapping("/{orderNumber}/cancel")
    public ResponseEntity<Order> cancel(@PathVariable String orderNumber) {
        return ResponseEntity.ok(orderService.cancelOrder(orderNumber));
    }
}
