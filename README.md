# Java Microservices + Spring AI Gemini Copilot + Angular UI

A full-stack microservices application using **Java 25**, **Spring Boot 3.5**, **Spring Cloud (Eureka + Gateway)**, **Resilience4j**, **Spring AI (Google Gemini)**, **Local PostgreSQL** (Database-per-Service via isolated schemas), and **Angular 19**.

## Services & Ports

| Service | Port | Postgres Schema | Purpose |
| :--- | :--- | :--- | :--- |
| `discovery-server` | `8761` | — | Netflix Eureka Service Registry |
| `api-gateway` | `8080` | — | Single entry point, CORS & `lb://` routing |
| `product-service` | `8081` | `product_schema` | Product catalog + seeded sample items |
| `inventory-service` | `8082` | `inventory_schema` | Stock levels, reserve & release endpoints |
| `order-service` | `8083` | `order_schema` | Order orchestration + Resilience4j Circuit Breaker |
| `ai-chatbot-service` | `8084` | `chatbot_schema` | Spring AI + Gemini (`@Tool` calling) + persistent chat history |
| `angular-ui` | `4200` | — | Angular UI with Chat History sidebar + Store/Orders view |

---

## Prerequisites

- **Java 25** (`JAVA_HOME` pointing to JDK 25)
- **Maven 3.9+**
- **Local PostgreSQL** running on `localhost:5432`
- **Node.js 20+** (for Angular UI)
- **`GEMINI_API_KEY`** from Google AI Studio

---

## Environment Variables (PowerShell)

```powershell
$env:JAVA_HOME = "C:\Users\Prasad Shinde\.jdk\jdk-25.0.2"
$env:DB_HOST = "localhost"
$env:DB_PORT = "5432"
$env:DB_NAME = "postgres"
$env:DB_USER = "postgres"
$env:DB_PASSWORD = "your_postgres_password"
$env:GEMINI_API_KEY = "your_gemini_api_key"
```

> Each microservice automatically creates its own PostgreSQL schema (`product_schema`, `inventory_schema`, `order_schema`, `chatbot_schema`) on startup.

---

## How to Run

### Quick Start (Recommended)
Run the included PowerShell scripts from the project root:
```powershell
.\start-all.ps1   # Starts all 6 microservices + Angular UI in the background (logs in .\logs\)
.\stop-all.ps1    # Stops all running services
```
Then open **http://localhost:4200** in your browser.

### Manual Run
#### 1. Build Backend
```powershell
mvn clean package -DskipTests
```

### 2. Start Microservices (in separate terminals, or in order)
1. `mvn -pl discovery-server spring-boot:run`
2. `mvn -pl api-gateway spring-boot:run`
3. `mvn -pl product-service spring-boot:run`
4. `mvn -pl inventory-service spring-boot:run`
5. `mvn -pl order-service spring-boot:run`
6. `mvn -pl ai-chatbot-service spring-boot:run`

### 3. Start Angular UI
```powershell
cd angular-ui
npm install
npm start
```
Open **http://localhost:4200** in your browser.
