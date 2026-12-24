package com.copilot.inventory.controller;

import com.copilot.inventory.model.InventoryItem;
import com.copilot.inventory.repository.InventoryRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/inventory")
public class InventoryController {
    private final InventoryRepository inventoryRepository;

    public InventoryController(InventoryRepository inventoryRepository) {
        this.inventoryRepository = inventoryRepository;
    }

    @GetMapping
    public List<InventoryItem> getAll() {
        return inventoryRepository.findAll();
    }

    @GetMapping("/{sku}")
    public ResponseEntity<InventoryItem> getBySku(@PathVariable String sku) {
        return inventoryRepository.findBySku(sku)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping("/reserve")
    @Transactional
    public ResponseEntity<Map<String, Object>> reserve(@RequestParam String sku, @RequestParam int quantity) {
        InventoryItem item = inventoryRepository.findBySku(sku).orElse(null);
        if (item == null || quantity <= 0 || item.getAvailableQuantity() < quantity) {
            return ResponseEntity.badRequest().body(Map.of(
                    "reserved", false,
                    "sku", sku,
                    "message", item == null ? "SKU not found" : "Insufficient stock"
            ));
        }
        item.setAvailableQuantity(item.getAvailableQuantity() - quantity);
        item.setReservedQuantity(item.getReservedQuantity() + quantity);
        inventoryRepository.save(item);
        return ResponseEntity.ok(Map.of(
                "reserved", true,
                "sku", sku,
                "availableQuantity", item.getAvailableQuantity()
        ));
    }

    @PostMapping("/release")
    @Transactional
    public ResponseEntity<Map<String, Object>> release(@RequestParam String sku, @RequestParam int quantity) {
        InventoryItem item = inventoryRepository.findBySku(sku).orElse(null);
        if (item == null || quantity <= 0) {
            return ResponseEntity.badRequest().body(Map.of("released", false, "sku", sku));
        }
        int releaseQty = Math.min(quantity, item.getReservedQuantity());
        item.setReservedQuantity(item.getReservedQuantity() - releaseQty);
        item.setAvailableQuantity(item.getAvailableQuantity() + releaseQty);
        inventoryRepository.save(item);
        return ResponseEntity.ok(Map.of(
                "released", true,
                "sku", sku,
                "availableQuantity", item.getAvailableQuantity()
        ));
    }
}
