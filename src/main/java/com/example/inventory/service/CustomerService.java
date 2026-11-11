package com.example.inventory.service;

import com.example.inventory.dto.request.CustomerRequest;
import com.example.inventory.dto.request.PageParams;
import com.example.inventory.dto.response.CustomerResponse;
import com.example.inventory.dto.response.CustomerSpendingResponse;
import com.example.inventory.dto.response.PageResponse;
import com.example.inventory.entity.Customer;
import com.example.inventory.entity.OrderStatus;
import com.example.inventory.exception.BusinessException;
import com.example.inventory.exception.ResourceNotFoundException;
import com.example.inventory.repository.CustomerRepository;
import com.example.inventory.repository.OrderRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.Set;

@Service
public class CustomerService {

    public static final Set<String> SORTABLE_FIELDS = Set.of("id", "firstName", "lastName", "email");

    private final CustomerRepository customerRepository;
    private final OrderRepository orderRepository;

    public CustomerService(CustomerRepository customerRepository, OrderRepository orderRepository) {
        this.customerRepository = customerRepository;
        this.orderRepository = orderRepository;
    }

    @Transactional(readOnly = true)
    public PageResponse<CustomerResponse> getCustomers(PageParams pageParams, String lastName) {
        Pageable pageable = PageableFactory.create(pageParams, SORTABLE_FIELDS);
        Page<Customer> page = (lastName == null || lastName.isBlank())
                ? customerRepository.findAll(pageable)
                : customerRepository.findByLastNameContainingIgnoreCase(lastName.trim(), pageable);
        return PageResponse.from(page, CustomerResponse::from);
    }

    @Transactional(readOnly = true)
    public CustomerResponse getCustomer(Long id) {
        return CustomerResponse.from(findCustomer(id));
    }

    /** Total spending of a customer, using the custom @Query methods. Cancelled orders are ignored. */
    @Transactional(readOnly = true)
    public CustomerSpendingResponse getSpending(Long id) {
        Customer customer = findCustomer(id);
        BigDecimal total = orderRepository.calculateTotalSpentByCustomer(id, OrderStatus.CANCELLED);
        long orderCount = orderRepository.countOrdersByCustomer(id, OrderStatus.CANCELLED);
        BigDecimal safeTotal = (total == null ? BigDecimal.ZERO : total).setScale(2, RoundingMode.HALF_UP);
        return new CustomerSpendingResponse(customer.getId(), customer.getFullName(), orderCount, safeTotal);
    }

    @Transactional
    public CustomerResponse createCustomer(CustomerRequest request) {
        String email = normalizeEmail(request.email());
        if (customerRepository.existsByEmailIgnoreCase(email)) {
            throw new BusinessException("A customer with email '" + email + "' already exists");
        }
        Customer customer = new Customer(
                request.firstName().trim(),
                request.lastName().trim(),
                email,
                request.phone());
        return CustomerResponse.from(customerRepository.save(customer));
    }

    @Transactional
    public CustomerResponse updateCustomer(Long id, CustomerRequest request) {
        Customer customer = findCustomer(id);
        String email = normalizeEmail(request.email());
        if (customerRepository.existsByEmailIgnoreCaseAndIdNot(email, id)) {
            throw new BusinessException("A customer with email '" + email + "' already exists");
        }
        customer.setFirstName(request.firstName().trim());
        customer.setLastName(request.lastName().trim());
        customer.setEmail(email);
        customer.setPhone(request.phone());
        return CustomerResponse.from(customer);
    }

    /** Customers with order history are kept so orders stay valid. */
    @Transactional
    public void deleteCustomer(Long id) {
        Customer customer = findCustomer(id);
        if (orderRepository.existsByCustomerId(id)) {
            throw new BusinessException("Customer " + id + " cannot be deleted because they have orders");
        }
        customerRepository.delete(customer);
    }

    private Customer findCustomer(Long id) {
        return customerRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Customer", id));
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
