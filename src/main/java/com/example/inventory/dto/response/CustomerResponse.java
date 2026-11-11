package com.example.inventory.dto.response;

import com.example.inventory.entity.Customer;

public record CustomerResponse(Long id, String firstName, String lastName, String email, String phone) {

    public static CustomerResponse from(Customer customer) {
        return new CustomerResponse(
                customer.getId(),
                customer.getFirstName(),
                customer.getLastName(),
                customer.getEmail(),
                customer.getPhone()
        );
    }
}
