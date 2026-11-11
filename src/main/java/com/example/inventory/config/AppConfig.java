package com.example.inventory.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class AppConfig {

    /** Injected wherever the current time is needed, so tests can control it. */
    @Bean
    public Clock clock() {
        return Clock.systemDefaultZone();
    }
}
