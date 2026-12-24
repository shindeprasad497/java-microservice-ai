package com.copilot.chatbot.tools;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Map;

@Component
public class StoreMicroserviceTools {
    private final RestClient restClient;

    public StoreMicroserviceTools(RestClient.Builder restClientBuilder) {
        this.restClient = restClientBuilder.build();
    }

    @Tool(description = "List all products in the catalog with their SKU, name, category, description, and price.")
    public String listProducts() {
        return restClient.get()
                .uri("http://product-service/api/products")
                .retrieve()
                .body(String.class);
    }

    @Tool(description = "Search products by keyword in name or category.")
    public String searchProducts(@ToolParam(description = "Search keyword, e.g. 'headphones' or 'Audio'") String query) {
        return restClient.get()
                .uri("http://product-service/api/products/search?q={q}", query)
                .retrieve()
                .body(String.class);
    }

    @Tool(description = "Check available and reserved stock quantity for a specific product SKU.")
    public String checkInventory(@ToolParam(description = "Product SKU, e.g. 'SKU-1001'") String sku) {
        return restClient.get()
                .uri("http://inventory-service/api/inventory/{sku}", sku)
                .retrieve()
                .body(String.class);
    }

    @Tool(description = "List all customer orders with their orderNumber, SKU, quantity, totalPrice, and status.")
    public String listOrders() {
        return restClient.get()
                .uri("http://order-service/api/orders")
                .retrieve()
                .body(String.class);
    }

    @Tool(description = "Place a new order for a product SKU and quantity.")
    public String placeOrder(
            @ToolParam(description = "Product SKU, e.g. 'SKU-1001'") String sku,
            @ToolParam(description = "Quantity to order, must be >= 1") int quantity) {
        return restClient.post()
                .uri("http://order-service/api/orders")
                .body(Map.of("sku", sku, "quantity", quantity))
                .retrieve()
                .body(String.class);
    }

    @Tool(description = "Cancel an existing order by its orderNumber, e.g. 'ORD-1A2B3C4D'.")
    public String cancelOrder(@ToolParam(description = "Order number to cancel") String orderNumber) {
        return restClient.post()
                .uri("http://order-service/api/orders/{orderNumber}/cancel", orderNumber)
                .retrieve()
                .body(String.class);
    }
}
