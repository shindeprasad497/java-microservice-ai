# Microservices Internals & Interview Preparation Guide

A beginner-friendly guide explaining **how microservices components and design patterns work under the hood**, how they are implemented in **Java / Spring Boot** (with references to your project), and **common interview questions with simple answers**.

---

## Part 1: How Core Components Work Internally

### 1. Service Discovery (Eureka — `discovery-server`)
- **Problem:** In microservices, IP addresses and ports change dynamically (containers restart, scale up/down). Hardcoding `localhost:8081` breaks.
- **Internal Working:**
  1. **Register:** On startup, `product-service` sends its name (`product-service`), host, and port to Eureka (`8761`).
  2. **Heartbeat:** Every 30 seconds, each service sends a heartbeat (`"I'm alive"`). If Eureka misses heartbeats for ~90s, it evicts that instance.
  3. **Local Cache & Load Balancing:** `order-service` fetches the registry list and caches it locally. When you call `http://product-service/api/products` using `@LoadBalanced RestClient.Builder`, Spring Cloud LoadBalancer picks an instance (round-robin) **on the client side**.

### 2. API Gateway (`api-gateway`)
- **Problem:** Clients (Angular UI) shouldn't know 5 different ports (`8081`, `8082`, `8083`, `8084`) or deal with CORS/auth on every service.
- **Internal Working:**
  1. Request hits `http://localhost:8080/api/orders`.
  2. **Predicate** matches `/api/orders/**`.
  3. **Filters** run before/after forwarding (CORS headers, rate limiting, JWT check, logging).
  4. **Routing** resolves `lb://order-service` via Eureka and proxies the request to an active instance.

### 3. Database-per-Service
- **Rule:** Each service owns its private schema (`product_schema`, `inventory_schema`, `order_schema`, `chatbot_schema`).
- **Why?** If `order-service` directly joined tables in `product_schema`, any schema change in `product-service` would break `order-service`. Keeping schemas separate lets teams deploy and scale independently.

---

## Part 2: Deep Dive — Key Patterns & How to Implement Them

### 1. Distributed Transactions (Saga Pattern)

#### Why not normal `@Transactional` or 2PC?
- `@Transactional` only works inside **one** database.
- **2PC (Two-Phase Commit)** locks rows across multiple databases until all services say "ready". It is slow and blocks everything if one service is down.

#### How the Saga Pattern Works
A **Saga** breaks a distributed business flow into **local transactions** across services. If step 3 fails, you run **compensating transactions** to undo steps 1 and 2.

```mermaid
stateDiagram-v2
    [*] --> ReserveInventory: 1. Order calls Inventory /reserve
    ReserveInventory --> SaveOrder: 2. Stock reserved -> Save CONFIRMED
    ReserveInventory --> FailedOrder: Stock insufficient -> Save FAILED
    SaveOrder --> CancelRequested: User cancels order
    CancelRequested --> ReleaseInventory: 3. Compensate -> Inventory /release
    ReleaseInventory --> [*]
```

#### Two Ways to Implement Saga
1. **Orchestration (Used in your `OrderOrchestratorService`):**
   - One central coordinator (`order-service`) calls `product-service`, then `inventory-service/reserve`, then saves `CONFIRMED`.
   - On cancellation, `order-service` explicitly calls `inventory-service/release` (the compensating action).
   - *Best for:* Easy-to-follow workflows with 2–5 steps.
2. **Choreography (Event-Driven with Kafka/RabbitMQ):**
   - `order-service` publishes `OrderCreated` → `inventory-service` listens, reserves stock, publishes `StockReserved` → `payment-service` listens, charges card, publishes `PaymentCompleted` (or `PaymentFailed`, which triggers `inventory-service` to release stock).
   - *Best for:* Highly decoupled, large systems.

> [!TIP]
> **Transactional Outbox Pattern:** When using Kafka, never do `db.save(order); kafka.send(event);` naively—if the app crashes in between, DB and Kafka go out of sync. Instead, save the `Order` and an `OutboxEvent` row in the **same local DB transaction**, and have a background poller/Debezium publish the outbox row to Kafka.

---

### 2. Circuit Breaker (Resilience4j)

#### Problem
If `inventory-service` hangs for 30 seconds, every thread in `order-service` waits on it, causing `order-service` to run out of threads and crash too (**cascading failure**).

#### Internal State Machine
```mermaid
stateDiagram-v2
    [*] --> CLOSED
    CLOSED --> OPEN: Failure rate >= threshold (e.g. 50% in last 5 calls)
    OPEN --> HALF_OPEN: Wait duration expires (e.g. 10s)
    HALF_OPEN --> CLOSED: Trial calls succeed
    HALF_OPEN --> OPEN: Trial calls fail
```

1. **CLOSED (Normal):** Requests pass through. Resilience4j tracks the last `N` calls (`slidingWindowSize: 5`).
2. **OPEN (Tripped):** If ≥ 50% fail/timeout, the breaker opens. New calls **fail fast in 0ms** without even calling the broken service, and immediately run your `fallbackMethod`.
3. **HALF-OPEN (Testing recovery):** After `waitDurationInOpenState: 10s`, a few trial calls are allowed through. If they succeed → `CLOSED`; if they fail → `OPEN` again.

#### How It's Implemented (Spring Boot + Resilience4j)
In `application.yml`:
```yaml
resilience4j:
  circuitbreaker:
    instances:
      orderDependencies:
        slidingWindowSize: 5
        failureRateThreshold: 50
        waitDurationInOpenState: 10s
```
In Java (`OrderOrchestratorService`):
```java
@CircuitBreaker(name = "orderDependencies", fallbackMethod = "placeOrderFallback")
public Order placeOrder(String sku, int quantity) { ... }

public Order placeOrderFallback(String sku, int quantity, Throwable ex) {
    // Return graceful fallback instead of crashing
}
```
> [!WARNING]
> **Common Gotcha:** `@CircuitBreaker` uses Spring AOP proxies. Calling `this.myMethod()` inside the same class **bypasses** the proxy! Put the `@CircuitBreaker` method in a separate Spring bean (or handle fallback explicitly) when calling from inside the same class.

---

### 3. Service-to-Service Auth Propagation (OAuth2 + JWT)

#### Internal Working
1. **Login:** User logs in via **Auth Server** (e.g., Keycloak / Spring Authorization Server) and gets a signed **JWT** (contains `sub`, `roles`, `exp`, signed with Auth Server's private key).
2. **Gateway Check:** Angular sends `Authorization: Bearer <jwt>` to `api-gateway`. The Gateway validates the JWT signature using the Auth Server's public key (**JWKS** endpoint) — no DB call needed!
3. **Token Relay (Gateway → Service A):** The Gateway forwards the same `Authorization: Bearer <jwt>` header downstream.
4. **Service-to-Service (Service A → Service B):** When `order-service` calls `inventory-service` via `RestClient`, a `ClientHttpRequestInterceptor` reads the incoming JWT from `SecurityContextHolder` (or `RequestContextHolder`) and attaches `Authorization: Bearer <jwt>` to the outgoing request.
5. **Local Validation:** `inventory-service` (configured as an OAuth2 Resource Server) verifies the JWT signature and checks roles (`@PreAuthorize("hasRole('ADMIN')")`) locally.

#### Minimal `RestClient` Token Propagation Example
```java
@Bean
@LoadBalanced
RestClient.Builder restClientBuilder() {
    return RestClient.builder().requestInterceptor((request, body, execution) -> {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwtAuth) {
            request.getHeaders().setBearerAuth(jwtAuth.getToken().getTokenValue());
        }
        return execution.execute(request, body);
    });
}
```

---

## Part 3: Top Interview Questions & Simple Answers

1. **When should you NOT use microservices?**
   - *Answer:* For small teams, early-stage MVPs, or simple CRUD apps. Microservices add network latency, distributed debugging, and operational overhead—start with a **modular monolith** and split only when scaling or team independence requires it.

2. **What is the difference between a Load Balancer and an API Gateway?**
   - *Answer:* A Load Balancer (L4/L7) distributes traffic across identical instances of a service. An API Gateway sits in front of *all* services and handles cross-cutting concerns: routing, authentication, rate limiting, CORS, and request/response transformation.

3. **Synchronous (REST/gRPC) vs. Asynchronous (Kafka/RabbitMQ) — when to use which?**
   - *Answer:* Use **Synchronous** when the caller needs an immediate answer (e.g., checking product price before checkout). Use **Asynchronous** when the caller doesn't need to wait or you want decoupling (e.g., sending an order confirmation email or analytics).

4. **How do you query data that lives in two different microservices without SQL joins?**
   - *Answer:* Two main ways:
     1. **API Composition:** A service (or Gateway/BFF) calls both services over REST and merges the JSON in memory.
     2. **CQRS (Command Query Responsibility Segregation):** Listen to events from both services and maintain a denormalized read-only view/table for fast queries.

5. **What is Idempotency and why is it critical in microservices?**
   - *Answer:* An operation is idempotent if calling it multiple times produces the same result as calling it once. Network timeouts cause retries—without an **Idempotency Key** (e.g., `X-Idempotency-Key` stored in Redis/DB), retrying a `POST /pay` request could charge a customer twice.

6. **What is the difference between Retry and Circuit Breaker?**
   - *Answer:* **Retry** assumes the failure is temporary (a brief network blip) and tries again (ideally with **exponential backoff + jitter**). **Circuit Breaker** stops calling a service completely when it is persistently down, protecting threads and giving the downstream service time to recover.

7. **What is the Bulkhead Pattern?**
   - *Answer:* Named after ship compartments—you isolate thread pools or connection limits per downstream dependency. If `payment-service` hangs and fills its 10-thread bulkhead, `product-service` calls still have their own threads and stay healthy.

8. **How do you debug a request across 5 microservices? (Distributed Tracing)**
   - *Answer:* Using **Correlation IDs** (`traceId` and `spanId`). The API Gateway generates a `traceId` and passes it in HTTP headers (e.g., W3C `traceparent`). Every service logs the same `traceId` and sends timing spans to **Zipkin / Jaeger / OpenTelemetry** so you can view the entire call tree in one place.

9. **What is Eventual Consistency?**
   - *Answer:* Unlike a single SQL database (immediate/strong consistency), distributed services update their own databases via events/APIs, so all services become consistent *shortly after* (milliseconds to seconds) rather than in the exact same lock.

10. **What is a Dead Letter Queue (DLQ)?**
    - *Answer:* In Kafka/RabbitMQ, if a consumer fails to process a malformed ("poison pill") message after `N` retries, it moves the message to a **DLQ** topic so it doesn't block the rest of the queue, allowing engineers to inspect and replay it later.
