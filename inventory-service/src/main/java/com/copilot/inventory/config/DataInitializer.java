package com.copilot.inventory.config;

import com.copilot.inventory.model.InventoryItem;
import com.copilot.inventory.repository.InventoryRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class DataInitializer {
    @Bean
    CommandLineRunner seedInventory(InventoryRepository repository) {
        return args -> {
            if (repository.count() == 0) {
                repository.saveAll(List.of(
                        new InventoryItem("SKU-1001", 25),
                        new InventoryItem("SKU-1002", 14),
                        new InventoryItem("SKU-1003", 40),
                        new InventoryItem("SKU-1004", 8),
                        new InventoryItem("SKU-1005", 30)
                ));
            }
        };
    }
}
