package com.example.inventory.service;

import com.example.inventory.TestData;
import com.example.inventory.dto.request.OrderItemRequest;
import com.example.inventory.dto.request.OrderRequest;
import com.example.inventory.dto.response.OrderResponse;
import com.example.inventory.entity.Category;
import com.example.inventory.entity.Customer;
import com.example.inventory.entity.Order;
import com.example.inventory.entity.OrderItem;
import com.example.inventory.entity.OrderStatus;
import com.example.inventory.entity.Product;
import com.example.inventory.exception.BusinessException;
import com.example.inventory.exception.ResourceNotFoundException;
import com.example.inventory.repository.CustomerRepository;
import com.example.inventory.repository.OrderRepository;
import com.example.inventory.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private OrderRepository orderRepository;
    @Mock
    private CustomerRepository customerRepository;
    @Mock
    private ProductRepository productRepository;

    private OrderService orderService;

    private Customer customer;
    private Product wallet;
    private Product belt;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(Instant.parse("2026-01-15T10:00:00Z"), ZoneOffset.UTC);
        orderService = new OrderService(orderRepository, customerRepository, productRepository, fixedClock);
        Category category = TestData.category(1L, "Accessories");
        customer = TestData.customer(1L, "nino@example.com");
        wallet = TestData.product(10L, "Wallet", "45.00", 5, category);
        belt = TestData.product(11L, "Belt", "39.90", 2, category);
    }

    @Test
    void createOrder_validRequest_calculatesTotalAndDeductsStock() {
        when(customerRepository.findById(1L)).thenReturn(Optional.of(customer));
        when(productRepository.findAllByIdForUpdate(anyCollection())).thenReturn(List.of(wallet, belt));
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));

        OrderResponse response = orderService.createOrder(new OrderRequest(1L, List.of(
                new OrderItemRequest(10L, 2),
                new OrderItemRequest(11L, 1))));

        // 2 x 45.00 + 1 x 39.90 = 129.90
        assertThat(response.totalAmount()).isEqualByComparingTo("129.90");
        assertThat(response.status()).isEqualTo(OrderStatus.PENDING);
        assertThat(response.orderDate()).isEqualTo(LocalDateTime.of(2026, 1, 15, 10, 0));
        assertThat(response.items()).hasSize(2);
        assertThat(wallet.getStockQuantity()).isEqualTo(3);
        assertThat(belt.getStockQuantity()).isEqualTo(1);
    }

    @Test
    void createOrder_sameProductTwice_isMergedIntoOneLine() {
        when(customerRepository.findById(1L)).thenReturn(Optional.of(customer));
        when(productRepository.findAllByIdForUpdate(anyCollection())).thenReturn(List.of(wallet));
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));

        OrderResponse response = orderService.createOrder(new OrderRequest(1L, List.of(
                new OrderItemRequest(10L, 1),
                new OrderItemRequest(10L, 2))));

        assertThat(response.items()).hasSize(1);
        assertThat(response.items().get(0).quantity()).isEqualTo(3);
        assertThat(wallet.getStockQuantity()).isEqualTo(2);
    }

    @Test
    void createOrder_insufficientStock_throwsAndSavesNothing() {
        when(customerRepository.findById(1L)).thenReturn(Optional.of(customer));
        when(productRepository.findAllByIdForUpdate(anyCollection())).thenReturn(List.of(wallet, belt));

        assertThatThrownBy(() -> orderService.createOrder(new OrderRequest(1L, List.of(
                new OrderItemRequest(10L, 1),
                new OrderItemRequest(11L, 3)))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Insufficient stock")
                .hasMessageContaining("requested 3, available 2");

        verify(orderRepository, never()).save(any());
        assertThat(wallet.getStockQuantity()).isEqualTo(5);
        assertThat(belt.getStockQuantity()).isEqualTo(2);
    }

    @Test
    void createOrder_unknownCustomer_throwsNotFound() {
        when(customerRepository.findById(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.createOrder(
                new OrderRequest(9L, List.of(new OrderItemRequest(10L, 1)))))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Customer not found with id 9");
    }

    @Test
    void createOrder_unknownProduct_throwsNotFound() {
        when(customerRepository.findById(1L)).thenReturn(Optional.of(customer));
        when(productRepository.findAllByIdForUpdate(anyCollection())).thenReturn(List.of(wallet));

        assertThatThrownBy(() -> orderService.createOrder(new OrderRequest(1L, List.of(
                new OrderItemRequest(10L, 1),
                new OrderItemRequest(777L, 1)))))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("[777]");
    }

    @Test
    void cancelOrder_restoresStock() {
        Order order = pendingOrderWith(wallet, 2);
        when(orderRepository.findByIdForUpdate(50L)).thenReturn(Optional.of(order));
        when(productRepository.findAllByIdForUpdate(anyCollection())).thenReturn(List.of(wallet));

        OrderResponse response = orderService.updateStatus(50L, OrderStatus.CANCELLED);

        assertThat(response.status()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(wallet.getStockQuantity()).isEqualTo(7);
    }

    @Test
    void cancelOrder_twice_isRejected_soStockIsNotRestoredTwice() {
        Order order = pendingOrderWith(wallet, 2);
        order.setStatus(OrderStatus.CANCELLED);
        when(orderRepository.findByIdForUpdate(50L)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.updateStatus(50L, OrderStatus.CANCELLED))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("already CANCELLED");
        assertThat(wallet.getStockQuantity()).isEqualTo(5);
    }

    @Test
    void updateStatus_illegalTransition_isRejected() {
        Order order = pendingOrderWith(wallet, 1);
        when(orderRepository.findByIdForUpdate(50L)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.updateStatus(50L, OrderStatus.DELIVERED))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Cannot change order 50 from PENDING to DELIVERED");
    }

    @Test
    void deleteOrder_shipped_isRejected() {
        Order order = pendingOrderWith(wallet, 1);
        order.setStatus(OrderStatus.SHIPPED);
        when(orderRepository.findByIdForUpdate(50L)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.deleteOrder(50L))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("SHIPPED");
        verify(orderRepository, never()).delete(any());
    }

    private Order pendingOrderWith(Product product, int quantity) {
        Order order = new Order(customer, LocalDateTime.now());
        ReflectionTestUtils.setField(order, "id", 50L);
        order.addItem(new OrderItem(product, quantity, product.getPrice()));
        return order;
    }
}
