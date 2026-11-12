package com.example.inventory.service;

import com.example.inventory.dto.request.CustomerRequest;
import com.example.inventory.dto.request.PageParams;
import com.example.inventory.dto.response.CustomerResponse;
import com.example.inventory.dto.response.CustomerSpendingResponse;
import com.example.inventory.dto.response.PageResponse;
import com.example.inventory.dto.response.ProductResponse;
import com.example.inventory.entity.Customer;
import com.example.inventory.entity.OrderStatus;
import com.example.inventory.entity.Product;
import com.example.inventory.exception.BusinessException;
import com.example.inventory.exception.ResourceNotFoundException;
import com.example.inventory.repository.CustomerRepository;
import com.example.inventory.repository.OrderRepository;
import com.example.inventory.repository.ProductRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import com.example.inventory.util.PageableFactory;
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
    private final ProductRepository productRepository;

    public CustomerService(CustomerRepository customerRepository,
                           OrderRepository orderRepository,
                           ProductRepository productRepository) {
        this.customerRepository = customerRepository;
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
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

    // ------------------------------------------------------------ favourites (@ManyToMany)

    /** The customer's favourite products, paginated and sorted (derived query over the join table). */
    @Transactional(readOnly = true)
    public PageResponse<ProductResponse> getFavoriteProducts(Long customerId, PageParams pageParams) {
        findCustomer(customerId);
        Pageable pageable = PageableFactory.create(pageParams, ProductService.SORTABLE_FIELDS);
        return PageResponse.from(productRepository.findByFavoredById(customerId, pageable), ProductResponse::from);
    }

    /** Adds a product to the customer's favourites. Adding it twice is harmless (idempotent). */
    @Transactional
    public void addFavoriteProduct(Long customerId, Long productId) {
        Customer customer = findCustomer(customerId);
        customer.addFavoriteProduct(findProduct(productId));
    }

    /** Removes a product from the customer's favourites; 404 if it was not a favourite. */
    @Transactional
    public void removeFavoriteProduct(Long customerId, Long productId) {
        Customer customer = findCustomer(customerId);
        Product product = findProduct(productId);
        if (!customer.removeFavoriteProduct(product)) {
            throw new ResourceNotFoundException(
                    "Product " + productId + " is not in the favourites of customer " + customerId);
        }
    }

    // ------------------------------------------------------------ helpers

    private Product findProduct(Long id) {
        return productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product", id));
    }

    private Customer findCustomer(Long id) {
        return customerRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Customer", id));
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
