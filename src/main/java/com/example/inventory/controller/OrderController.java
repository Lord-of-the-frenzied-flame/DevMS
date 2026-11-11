package com.example.inventory.controller;

import com.example.inventory.dto.request.OrderRequest;
import com.example.inventory.dto.request.OrderStatusUpdateRequest;
import com.example.inventory.dto.request.PageParams;
import com.example.inventory.dto.response.OrderResponse;
import com.example.inventory.dto.response.PageResponse;
import com.example.inventory.entity.OrderStatus;
import com.example.inventory.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import org.springdoc.core.annotations.ParameterObject;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.math.BigDecimal;
import java.net.URI;

@RestController
@RequestMapping("/api/orders")
@Tag(name = "Orders", description = "Order placement, status changes and stock handling")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping
    @Operation(summary = "List orders (paginated), optionally filtered by status and/or customer. "
            + "sortBy: id, orderDate, totalAmount, status")
    public PageResponse<OrderResponse> getOrders(
            @Valid @ParameterObject @ModelAttribute PageParams pageParams,
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(required = false) Long customerId) {
        return orderService.getOrders(pageParams, status, customerId);
    }

    @GetMapping("/high-value")
    @Operation(summary = "Orders with a total amount of at least minTotal")
    public PageResponse<OrderResponse> getHighValueOrders(
            @RequestParam BigDecimal minTotal,
            @Valid @ParameterObject @ModelAttribute PageParams pageParams) {
        return orderService.getOrdersWithTotalAtLeast(minTotal, pageParams);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get an order with its items")
    public OrderResponse getOrder(@PathVariable Long id) {
        return orderService.getOrder(id);
    }

    @PostMapping
    @Operation(summary = "Place an order. Stock is checked and deducted atomically")
    public ResponseEntity<OrderResponse> createOrder(@Valid @RequestBody OrderRequest request) {
        OrderResponse created = orderService.createOrder(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/{id}/status")
    @Operation(summary = "Change order status. PENDING→CONFIRMED|CANCELLED, CONFIRMED→SHIPPED|CANCELLED, "
            + "SHIPPED→DELIVERED. Cancelling restores stock once")
    public OrderResponse updateStatus(@PathVariable Long id, @Valid @RequestBody OrderStatusUpdateRequest request) {
        return orderService.updateStatus(id, request.status());
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete an order. PENDING/CONFIRMED orders get their stock restored; "
            + "SHIPPED/DELIVERED orders cannot be deleted")
    public ResponseEntity<Void> deleteOrder(@PathVariable Long id) {
        orderService.deleteOrder(id);
        return ResponseEntity.noContent().build();
    }
}
