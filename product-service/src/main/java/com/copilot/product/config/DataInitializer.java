package com.copilot.product.config;

import com.copilot.product.model.Product;
import com.copilot.product.repository.ProductRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.math.BigDecimal;
import java.util.List;

@Configuration
public class DataInitializer {
    @Bean
    CommandLineRunner seedProducts(ProductRepository repository) {
        return args -> {
            if (repository.count() == 0) {
                repository.saveAll(List.of(
                        new Product("SKU-1001", "Wireless Noise-Canceling Headphones", "Bluetooth 5.3 over-ear headphones with 30h battery", "Audio", new BigDecimal("89.99")),
                        new Product("SKU-1002", "Mechanical Keyboard RGB", "Hot-swappable tactile switches, compact 75% layout", "Peripherals", new BigDecimal("119.50")),
                        new Product("SKU-1003", "Ergonomic Wireless Mouse", "Silent click, 4000 DPI, USB-C rechargeable", "Peripherals", new BigDecimal("49.99")),
                        new Product("SKU-1004", "27-inch 4K USB-C Monitor", "IPS UHD display with 65W power delivery", "Displays", new BigDecimal("349.00")),
                        new Product("SKU-1005", "Aluminum Laptop Stand", "Foldable ventilated desk stand", "Accessories", new BigDecimal("34.99"))
                ));
            }
        };
    }
}
