# Architecture Guide — Java Microservices + Spring AI Gemini Copilot

This document explains the complete system architecture, service responsibilities, data flows, PostgreSQL schema isolation, microservices design patterns, and operational setup for this repository.

---

## 1. High-Level System Architecture

```mermaid
flowchart LR
    UI["Angular UI (:4200)"] -->|HTTP / REST| GW["API Gateway (:8080)"]
    GW <-->|Service Lookup| Eureka["Discovery Server / Eureka (:8761)"]

    GW -->|/api/products/**| Prod["product-service (:8081)"]
    GW -->|/api/inventory/**| Inv["inventory-service (:8082)"]
    GW -->|/api/orders/**| Ord["order-service (:8083)"]
    GW -->|/api/chat/**| Chat["ai-chatbot-service (:8084)"]

    Ord -->|"@LoadBalanced RestClient + CircuitBreaker"| Prod
    Ord -->|"@LoadBalanced RestClient + CircuitBreaker"| Inv

    Chat -->|Spring AI ChatClient| Gemini["Google Gemini API (gemini-3.5-flash-lite)"]
    Chat -->|"@Tool Function Calling"| Prod
    Chat -->|"@Tool Function Calling"| Inv
    Chat -->|"@Tool Function Calling"| Ord

    Prod --> ProdDB[("PostgreSQL: product_schema")]
    Inv --> InvDB[("PostgreSQL: inventory_schema")]
    Ord --> OrdDB[("PostgreSQL: order_schema")]
    Chat --> ChatDB[("PostgreSQL: chatbot_schema")]
```

---

## 2. Service-by-Service Breakdown

### 2.1 `discovery-server` (`8761`)
- **Role:** Netflix Eureka Service Registry.
- **Entrypoint:** `discovery-server/src/main/java/com/copilot/discovery/DiscoveryServerApplication.java` (`@EnableEurekaServer`).
- **Behavior:** All microservices register themselves here so `api-gateway`, `order-service`, and `ai-chatbot-service` resolve peers by logical service name (`lb://...` / `http://product-service`) without hardcoded host/port URLs.

### 2.2 `api-gateway` (`8080`)
- **Role:** Single entry point for the Angular frontend and external API callers.
- **Configuration:** `api-gateway/src/main/resources/application.yml`.
- **Responsibilities:**
  - Global CORS configuration allowing `http://localhost:4200`.
  - Load-balanced path routing via Eureka:
    - `/api/products/**` → `lb://product-service`
    - `/api/inventory/**` → `lb://inventory-service`
    - `/api/orders/**` → `lb://order-service`
    - `/api/chat/**` → `lb://ai-chatbot-service`

### 2.3 `product-service` (`8081`)
- **Role:** Owns the product catalog.
- **Database Schema:** `product_schema` (auto-created via Hikari `connection-init-sql`).
- **Table:** `products` (`id`, `sku` unique, `name`, `description`, `category`, `price`).
- **Seed Data:** `DataInitializer` seeds 5 sample products (`SKU-1001` through `SKU-1005`) if empty.
- **Endpoints:**
  - `GET /api/products` — list all products
  - `GET /api/products/{sku}` — fetch product by SKU
  - `GET /api/products/search?q=...` — case-insensitive search by name or category
  - `POST /api/products` — create a product

### 2.4 `inventory-service` (`8082`)
- **Role:** Owns stock levels and reservations.
- **Database Schema:** `inventory_schema`.
- **Table:** `inventory` (`id`, `sku` unique, `available_quantity`, `reserved_quantity`, `version` for JPA `@Version` optimistic locking).
- **Seed Data:** `DataInitializer` seeds initial stock for `SKU-1001` through `SKU-1005`.
- **Endpoints:**
  - `GET /api/inventory` — list all stock records
  - `GET /api/inventory/{sku}` — get stock for a SKU
  - `POST /api/inventory/reserve?sku=...&quantity=...` — atomically deducts `availableQuantity` and increments `reservedQuantity`
  - `POST /api/inventory/release?sku=...&quantity=...` — compensating action used during order cancellation

### 2.5 `order-service` (`8083`)
- **Role:** Orchestrates order creation and cancellation across `product-service` and `inventory-service`.
- **Database Schema:** `order_schema`.
- **Table:** `orders` (`id`, `order_number` unique, `sku`, `product_name`, `quantity`, `total_price`, `status`, `created_at`).
- **Resilience:** `OrderOrchestratorService.placeOrder` is guarded by Resilience4j `@CircuitBreaker(name = "orderDependencies", fallbackMethod = "placeOrderFallback")`. If a downstream service fails or the circuit opens, a `FAILED` order record is safely returned instead of cascading errors.
- **Endpoints:**
  - `GET /api/orders` — list orders (newest first)
  - `GET /api/orders/{orderNumber}` — get order details
  - `POST /api/orders` (`{ "sku": "...", "quantity": 1 }`) — validates product, reserves inventory, saves `CONFIRMED` order
  - `POST /api/orders/{orderNumber}/cancel` — releases reserved inventory and marks order `CANCELLED`

### 2.6 `ai-chatbot-service` (`8084`)
- **Role:** Spring AI Copilot addon integrating Google Gemini (`gemini-3.5-flash-lite`) with tool calling and persistent chat history.
- **Database Schema:** `chatbot_schema`.
- **Tables:**
  - `chat_sessions` (`id` UUID, `title`, `created_at`, `updated_at`)
  - `chat_messages` (`id`, `session_id`, `role` [`USER` | `ASSISTANT`], `content`, `created_at`)
- **Spring AI Tool Calling (`StoreMicroserviceTools`):**
  - `listProducts()`, `searchProducts(query)` → calls `product-service`
  - `checkInventory(sku)` → calls `inventory-service`
  - `listOrders()`, `placeOrder(sku, quantity)`, `cancelOrder(orderNumber)` → calls `order-service`
- **Resilience & Memory:**
  - Loads up to the last 10 messages of the session as conversation context before calling Gemini.
  - Protected by Resilience4j `@CircuitBreaker(name = "geminiAi", fallbackMethod = "geminiFallback")` plus safe exception fallback.
- **Endpoints:**
  - `GET /api/chat/sessions` — list chat sessions
  - `POST /api/chat/sessions` — create a new chat session
  - `GET /api/chat/sessions/{sessionId}/messages` — load chat history
  - `POST /api/chat/sessions/{sessionId}/messages` — send prompt, execute Gemini + tools, persist both turns
  - `DELETE /api/chat/sessions/{sessionId}` — delete session and its messages

### 2.7 `angular-ui` (`4200`)
- **Role:** Standalone Angular 19 single-page application.
- **Key Features:**
  - **Chat History Sidebar:** Create (`+ New Chat`), switch between persisted sessions, and delete sessions.
  - **Bottom-Anchored Auto-Scrolling Chat:** Messages sit above the composer and auto-scroll to the latest message on load, send, and reply.
  - **Top-Right Logged-In User Pill:** Displays user avatar, name, handle, and role with an inline profile editor persisted in `localStorage`.
  - **Store & Orders Tab:** Live catalog, stock counts, one-click `Order 1`, and order cancellation synced with backend state.

---

## 3. End-to-End Request Flow (AI Order Placement)

```mermaid
sequenceDiagram
    actor User
    participant UI as Angular UI (:4200)
    participant GW as API Gateway (:8080)
    participant Chat as ai-chatbot-service (:8084)
    participant Gemini as Gemini API
    participant Ord as order-service (:8083)
    participant Prod as product-service (:8081)
    participant Inv as inventory-service (:8082)

    User->>UI: "Order 1 SKU-1001"
    UI->>GW: POST /api/chat/sessions/{id}/messages
    GW->>Chat: Forward via lb://ai-chatbot-service
    Chat->>Chat: Save USER message & load history
    Chat->>Gemini: Prompt + StoreMicroserviceTools
    Gemini-->>Chat: Invoke tool placeOrder("SKU-1001", 1)
    Chat->>Ord: POST /api/orders
    Ord->>Prod: GET /api/products/SKU-1001
    Ord->>Inv: POST /api/inventory/reserve
    Ord-->>Chat: Order CONFIRMED (ORD-...)
    Chat->>Gemini: Tool result
    Gemini-->>Chat: Natural-language confirmation
    Chat->>Chat: Save ASSISTANT message to chatbot_schema
    Chat-->>UI: Return ChatMessage JSON
    UI-->>User: Render reply & refresh Store/Orders
```

---

## 4. Microservices Design Patterns Implemented

| Pattern | Implementation in This Repo |
| :--- | :--- |
| **API Gateway** | `api-gateway` routes all `/api/**` traffic and handles CORS centrally. |
| **Service Discovery** | `discovery-server` (Eureka) + `@LoadBalanced RestClient.Builder` across services. |
| **Database-per-Service** | Each domain service owns an isolated PostgreSQL schema (`product_schema`, `inventory_schema`, `order_schema`, `chatbot_schema`) with zero cross-schema SQL joins. |
| **Optimistic Locking** | `@Version` field on `InventoryItem` prevents lost updates on concurrent stock reservations. |
| **Orchestration + Compensation** | `OrderOrchestratorService` coordinates product lookup + stock reservation, and calls `/api/inventory/release` on cancellation. |
| **Circuit Breaker & Fallback** | Resilience4j `@CircuitBreaker` in `OrderOrchestratorService` and `ChatbotService`. |
| **AI Tool / Function Calling** | Spring AI `@Tool` methods in `StoreMicroserviceTools` let Gemini query and act on live microservices. |

---

## 5. Configuration & Operations

### Required Environment Variables
| Variable | Default | Purpose |
| :--- | :--- | :--- |
| `JAVA_HOME` | `C:\Program Files\Java\jdk-17.0.2` | JDK 17 root for Maven |
| `DB_HOST` | `localhost` | Local PostgreSQL host |
| `DB_PORT` | `5432` | Local PostgreSQL port |
| `DB_NAME` | `postgres` | PostgreSQL database name |
| `DB_USER` | `postgres` | PostgreSQL username |
| `DB_PASSWORD` | *(required)* | PostgreSQL password |
| `GEMINI_API_KEY` | *(required)* | Google AI Studio API key |

### Local Scripts
- `.\start-all.ps1` — Starts Eureka first, waits for port `8761`, launches all remaining services and Angular UI in the background, writes logs to `.\logs\`, and prints port health.
- `.\stop-all.ps1` — Stops all running service processes and frees ports `8761`, `8080`–`8084`, and `4200`.
