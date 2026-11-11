package com.example.inventory.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/** Swagger UI: http://localhost:8080/swagger-ui/index.html */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI inventoryOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Inventory & Order Management API")
                        .version("1.0.0")
                        .description("""
                                REST API for a small leather accessories business (wallets, belts, bags, \
                                passport covers): products, categories, customers, orders, stock tracking \
                                and product image uploads.""")
                        .contact(new Contact().name("Inventory API"))
                        .license(new License().name("For educational use")))
                .servers(List.of(new Server().url("http://localhost:8080").description("Local")));
    }
}
