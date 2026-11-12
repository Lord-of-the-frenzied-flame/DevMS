package com.example.inventory.controller;

import com.example.inventory.dto.request.CustomerRequest;
import com.example.inventory.dto.request.PageParams;
import com.example.inventory.dto.response.CustomerResponse;
import com.example.inventory.dto.response.CustomerSpendingResponse;
import com.example.inventory.dto.response.PageResponse;
import com.example.inventory.dto.response.ProductResponse;
import com.example.inventory.service.CustomerService;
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

import java.net.URI;

@RestController
@RequestMapping("/api/customers")
@Tag(name = "Customers", description = "Customer management")
public class CustomerController {

    private final CustomerService customerService;

    public CustomerController(CustomerService customerService) {
        this.customerService = customerService;
    }

    @GetMapping
    @Operation(summary = "List customers (paginated). sortBy: id, firstName, lastName, email")
    public PageResponse<CustomerResponse> getCustomers(
            @Valid @ParameterObject @ModelAttribute PageParams pageParams,
            @RequestParam(required = false) String lastName) {
        return customerService.getCustomers(pageParams, lastName);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a customer by id")
    public CustomerResponse getCustomer(@PathVariable Long id) {
        return customerService.getCustomer(id);
    }

    @GetMapping("/{id}/spending")
    @Operation(summary = "Total amount a customer has spent (cancelled orders excluded)")
    public CustomerSpendingResponse getSpending(@PathVariable Long id) {
        return customerService.getSpending(id);
    }

    @GetMapping("/{id}/favorites")
    @Operation(summary = "List the customer's favourite products (paginated). sortBy: id, name, price, stockQuantity")
    public PageResponse<ProductResponse> getFavoriteProducts(
            @PathVariable Long id,
            @Valid @ParameterObject @ModelAttribute PageParams pageParams) {
        return customerService.getFavoriteProducts(id, pageParams);
    }

    @PutMapping("/{id}/favorites/{productId}")
    @Operation(summary = "Add a product to the customer's favourites (idempotent)")
    public ResponseEntity<Void> addFavoriteProduct(@PathVariable Long id, @PathVariable Long productId) {
        customerService.addFavoriteProduct(id, productId);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{id}/favorites/{productId}")
    @Operation(summary = "Remove a product from the customer's favourites")
    public ResponseEntity<Void> removeFavoriteProduct(@PathVariable Long id, @PathVariable Long productId) {
        customerService.removeFavoriteProduct(id, productId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping
    @Operation(summary = "Create a customer (email must be unique)")
    public ResponseEntity<CustomerResponse> createCustomer(@Valid @RequestBody CustomerRequest request) {
        CustomerResponse created = customerService.createCustomer(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a customer")
    public CustomerResponse updateCustomer(@PathVariable Long id, @Valid @RequestBody CustomerRequest request) {
        return customerService.updateCustomer(id, request);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a customer (only if they have no orders)")
    public ResponseEntity<Void> deleteCustomer(@PathVariable Long id) {
        customerService.deleteCustomer(id);
        return ResponseEntity.noContent().build();
    }
}
