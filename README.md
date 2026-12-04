# Intelligent Inventory & Order Management

A Spring Boot REST API for managing products, inventory, customer orders, and simulated payments.

The application combines:

- Product catalog management
- At most one inventory record per product; products may have none
- Stock reservation and restoration
- Immutable inventory transaction history
- Order lifecycle management
- Idempotent payment processing
- Pessimistic database locking for concurrency

## Technology

- Java 17
- Spring Boot 4.1.2
- Spring Web MVC
- Spring Data JPA and Hibernate
- Jakarta Bean Validation
- Maven Wrapper
- MySQL for runtime and concurrency testing
- H2 for integration tests
- JUnit Jupiter

## Project Structure

```text
src/
|-- main/
|   |-- java/com/prabha/inventory/
|   |   |-- InventoryOrderManagementApplication.java
|   |   |-- product/
|   |   |-- inventory/
|   |   |-- order/
|   |   `-- payment/
|   `-- resources/
|       |-- application.properties
|       `-- application-local.properties
`-- test/
    |-- java/com/prabha/inventory/
    `-- resources/
        |-- application-test.properties
        `-- application-mysql-test.properties
```

The application follows a controller-service-repository-entity architecture. Controllers expose JSON endpoints, services enforce business rules in transactions, repositories access JPA entities, and REST exception handlers return structured errors.

## Domain Model

```text
Product 1 --- 0..1 Inventory
Product 1 --- * OrderItem
Order 1 --- * OrderItem
Product 1 --- * InventoryTransaction
Order 1 --- 0..1 Payment
```

### Product

Stores:

- SKU
- Name
- Description
- Price
- Active status

SKUs must be unique. Product price is stored with precision 19 and scale 2. Inactive or missing products cannot be used in an order.

### Inventory

Stores the available quantity for exactly one product. Quantity cannot be negative.

The application records inventory changes in `inventory_transactions`:

| Transaction type | Meaning |
|---|---|
| `STOCK_ADDED` | Initial positive stock |
| `STOCK_UPDATED` | Manual stock adjustment |
| `STOCK_RESERVED` | Quantity reserved for an order |
| `STOCK_RELEASED` | Quantity restored after cancellation/failure |

Transactions include quantity before/after, signed quantity changed, reference type/ID, reason, and timestamp.

### Order

An order has status:

- `PENDING`
- `CONFIRMED`
- `CANCELLED`

It contains order items that store the product quantity and a snapshot of the product's unit price. The order total is calculated at creation time.

Creating an order:

1. Validates items and rejects duplicate products.
2. Loads and validates active products.
3. Calculates the order total.
4. Persists the order and item price snapshots.
5. Reserves inventory with pessimistic row locks.
6. Rolls back completely if reservation fails.

### Payment

Payments are simulated through `SUCCESS` and `FAILURE` outcomes. They do not connect to an external payment provider.

- Success confirms a pending order.
- Failure cancels the order and restores reserved stock.
- The idempotency key prevents duplicate payments.
- The order may have only one payment.

## Database Configuration

### Local MySQL

`application-local.properties` provides the local database configuration.

Set these environment variables:

```powershell
$env:DB_URL="jdbc:mysql://localhost:3306/inventory_order_management"
$env:DB_USERNAME="your_database_username"
$env:DB_PASSWORD="your_database_password"
```

Database settings:

```properties
spring.jpa.hibernate.ddl-auto=update
spring.jpa.show-sql=true
spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver
```

Hibernate automatically updates the local schema. This project does not use Flyway or Liquibase.

### H2 Tests

`application-test.properties` uses an in-memory H2 database:

```properties
spring.datasource.url=jdbc:h2:mem:inventory_order_management_test;DB_CLOSE_DELAY=-1
spring.jpa.hibernate.ddl-auto=create-drop
```

### MySQL Concurrency Tests

Set:

```powershell
$env:MYSQL_TEST_URL="<jdbc-url>"
$env:MYSQL_TEST_USERNAME="your_mysql_test_username"
$env:MYSQL_TEST_PASSWORD="your_mysql_test_password"
```

The MySQL test profile uses `spring.jpa.hibernate.ddl-auto=validate`. The test schema must already be initialized.

## Running the Application

Windows:

```powershell
.\mvnw.cmd -Dspring-boot.run.profiles=local spring-boot:run
```

The default URL is:

```text
http://localhost:8080
```

Package and run the JAR:

```powershell
.\mvnw.cmd clean package
java -jar target/inventory-order-management-0.0.1-SNAPSHOT.jar --spring.profiles.active=local
```

## REST API

### Products

| Method | Endpoint | Status | Description |
|---|---|---:|---|
| `POST` | `/api/products` | 201 | Create a product |
| `GET` | `/api/products` | 200 | List products |
| `GET` | `/api/products/{id}` | 200 | Get a product |
| `PUT` | `/api/products/{id}` | 200 | Update a product |

Create a product:

```json
{
  "sku": "PHONE-1",
  "name": "Phone",
  "description": "Demo phone",
  "price": 499.99,
  "active": true
}
```

Example:

```powershell
Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/products" `
  -ContentType "application/json" `
  -Body '{"sku":"PHONE-1","name":"Phone","description":"Demo phone","price":499.99,"active":true}'
```

### Inventory

| Method | Endpoint | Status | Description |
|---|---|---:|---|
| `POST` | `/api/inventory/{productId}` | 201 | Create inventory |
| `GET` | `/api/inventory/{productId}` | 200 | Get inventory |
| `GET` | `/api/inventory/{productId}/transactions` | 200 | Get inventory history |
| `PUT` | `/api/inventory/{productId}/stock` | 200 | Manually adjust stock |
| `GET` | `/api/inventory` | 200 | List inventory |

Quantity request:

```json
{
  "quantity": 25
}
```

Create inventory:

```powershell
Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/inventory/1" `
  -ContentType "application/json" `
  -Body '{"quantity":25}'
```

Manually adjust stock:

```powershell
Invoke-RestMethod -Method Put -Uri "http://localhost:8080/api/inventory/1/stock" `
  -ContentType "application/json" `
  -Body '{"quantity":40}'
```

Retrieve history:

```powershell
Invoke-RestMethod -Method Get -Uri "http://localhost:8080/api/inventory/1/transactions"
```

### Orders

| Method | Endpoint | Status | Description |
|---|---|---:|---|
| `POST` | `/api/orders` | 201 | Create and reserve an order |
| `GET` | `/api/orders/{id}` | 200 | Get an order |
| `GET` | `/api/orders` | 200 | List orders |
| `POST` | `/api/orders/{id}/cancel` | 200 | Cancel a pending order |

Create an order:

```json
{
  "items": [
    {
      "productId": 1,
      "quantity": 2
    },
    {
      "productId": 2,
      "quantity": 1
    }
  ]
}
```

Example:

```powershell
Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/orders" `
  -ContentType "application/json" `
  -Body '{"items":[{"productId":1,"quantity":2},{"productId":2,"quantity":1}]}'
```

Retrieve or cancel an order:

```powershell
Invoke-RestMethod -Method Get -Uri "http://localhost:8080/api/orders/1"
Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/orders/1/cancel"
```

An order cannot contain duplicate products or non-positive quantities.

### Payments

| Method | Endpoint | Status | Description |
|---|---|---:|---|
| `POST` | `/api/orders/{orderId}/payments` | 201/200 | Create or replay a payment |
| `GET` | `/api/payments/{paymentId}` | 200 | Get a payment |

The `POST` endpoint requires an `Idempotency-Key` header.

Success example:

```powershell
Invoke-RestMethod -Method Post `
  -Uri "http://localhost:8080/api/orders/1/payments" `
  -ContentType "application/json" `
  -Headers @{ "Idempotency-Key" = "payment-attempt-001" } `
  -Body '{"simulatedOutcome":"SUCCESS"}'
```

Failure example:

```powershell
Invoke-RestMethod -Method Post `
  -Uri "http://localhost:8080/api/orders/1/payments" `
  -ContentType "application/json" `
  -Headers @{ "Idempotency-Key" = "payment-attempt-002" } `
  -Body '{"simulatedOutcome":"FAILURE"}'
```

Success and failure response bodies use `PaymentResponse`:

```json
{
  "id": 1,
  "orderId": 1,
  "amount": 499.99,
  "status": "SUCCESS",
  "createdAt": "2026-12-05T00:00:00Z",
  "processedAt": "2026-12-05T00:00:00Z"
}
```

## API Error Responses

Errors use a domain-specific JSON structure:

```json
{
  "message": "Human-readable error",
  "fieldErrors": {}
}
```

Common statuses:

| Status | Meaning |
|---:|---|
| `400` | Invalid or missing request data |
| `404` | Product, inventory, order, or payment not found |
| `409` | Duplicate, conflict, insufficient stock, or invalid state |
| `500` | Unexpected database integrity/server failure |

Validation field errors are returned in the `fieldErrors` map.

Examples:

Missing payment outcome (`400 Bad Request`):

```json
{
  "message": "Validation failed",
  "fieldErrors": {
    "simulatedOutcome": "Simulated outcome is required"
  }
}
```

Missing `Idempotency-Key` header or malformed payment JSON/outcome (`400 Bad Request`):

```json
{
  "message": "Invalid payment request.",
  "fieldErrors": {}
}
```

Duplicate SKU:

```json
{
  "message": "A product with SKU 'PHONE-1' already exists",
  "fieldErrors": {}
}
```

Validation failure:

```json
{
  "message": "Validation failed",
  "fieldErrors": {
    "quantity": "Quantity cannot be negative"
  }
}
```

## Concurrency Rules

Inventory reservation and stock adjustment use a JPA pessimistic write lock:

```java
@Lock(LockModeType.PESSIMISTIC_WRITE)
```

When two orders request the final inventory unit, only one order can reserve it. The other order receives a conflict.

Payment and order state changes also use pessimistic order locking. Spring transactions ensure that stock, order status, and payment changes are committed or rolled back together.

Payment idempotency behavior:

- Same key, order, and outcome replays the payment with HTTP 200.
- Same key reused for another order conflicts with HTTP 409.
- Same key reused with another outcome conflicts with HTTP 409.
- Concurrent different keys for the same order allow only one payment.

## Testing

Run the complete test suite:

```powershell
.\mvnw.cmd test
```

The standard Maven test run uses the H2 test profile and does not enable the MySQL-specific concurrency test. A verified run of the standard suite passed 55 tests, including the application context and H2 integration tests. The MySQL concurrency test has not been executed successfully in this repository verification environment and is not reported as passed.

Run a specific test class:

```powershell
.\mvnw.cmd -Dtest=OrderControllerIntegrationTests test
```

Run the MySQL concurrency test:

```powershell
.\mvnw.cmd -Dtest=MySqlOrderConcurrencyIT test
```

The MySQL test should be run against an isolated database because it creates and cleans test records.

Test coverage is organized by domain:

| Test class | Database/profile | Verified coverage |
|---|---|---|
| `InventoryOrderManagementApplicationTests` | H2/test context | Spring application context startup |
| `ProductControllerIntegrationTests` | H2/test profile | Product create, retrieve, update, validation, and duplicate SKU |
| `InventoryControllerIntegrationTests` | H2/test profile | Inventory create/retrieve/update, validation, and unique constraints |
| `InventoryTransactionIntegrationTests` | H2/test profile | Initial, manual, reservation, and release transaction history |
| `OrderControllerIntegrationTests` | H2/test profile | Order creation, price snapshots, stock reservation, cancellation, rollback, and concurrency |
| `PaymentControllerIntegrationTests` | H2/test profile | Successful/failed payments, replay, idempotency, conflict handling, and rollback |
| `MySqlOrderConcurrencyIT` | External MySQL/test profile | Intended last-unit concurrent order reservation test; requires a configured isolated database |

## Build

Clean and build:

```powershell
.\mvnw.cmd clean package
```

The executable JAR is generated under `target/`.

## Maven Dependencies

Runtime:

- `spring-boot-starter-data-jpa`
- `spring-boot-starter-validation`
- `spring-boot-starter-webmvc`
- `mysql-connector-j`
- `lombok`

Test:

- `h2`
- `spring-boot-starter-data-jpa-test`
- `spring-boot-starter-validation-test`
- `spring-boot-starter-webmvc-test`

## Current Scope and Limitations

- No frontend
- No authentication or authorization
- No customer/account entity
- No external payment provider
- No pagination
- No API versioning
- No Swagger/OpenAPI specification
- No Docker configuration
- No Flyway or Liquibase migrations
- No CI workflow
- No cache or message queue
- No distributed outbox or distributed transaction support

For complete implementation details, see [PROJECT_OVERVIEW.md](./PROJECT_OVERVIEW.md).
