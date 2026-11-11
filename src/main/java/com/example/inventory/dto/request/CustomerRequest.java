package com.example.inventory.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(description = "Data for creating or updating a customer")
public record CustomerRequest(

        @Schema(example = "Nino")
        @NotBlank(message = "First name cannot be blank")
        @Size(max = 100, message = "First name must be at most 100 characters")
        String firstName,

        @Schema(example = "Beridze")
        @NotBlank(message = "Last name cannot be blank")
        @Size(max = 100, message = "Last name must be at most 100 characters")
        String lastName,

        @Schema(example = "nino@example.com")
        @NotBlank(message = "Email cannot be blank")
        @Email(message = "Email must be a valid email address")
        @Size(max = 150, message = "Email must be at most 150 characters")
        String email,

        @Schema(example = "+995555123456")
        @Pattern(regexp = "^\\+?[0-9 ()-]{6,30}$", message = "Phone must contain 6-30 digits, spaces, (), - or a leading +")
        String phone
) {
}
