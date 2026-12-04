# Intelligent Inventory & Order Management - Project Overview

## 1. Project Summary

`intelligent-inventory-order-management` is a Java REST API for managing products, inventory levels, customer orders, and simulated payments. It is a monolithic Spring Boot application organized by domain: product, inventory, order, and payment.

The application provides:

- Product catalog CRUD operations.
- At most one inventory record per product; products may have none.
- Manual stock creation and adjustment.
- Immutable inventory transaction/audit history.
- Order creation with active-product validation and stock reservation.
- Order cancellation with stock restoration.
- Simulated successful or failed payments.
- Payment idempotency and payment replay protection.
- Pessimistic database locking for stock and order concurrency.
- H2 support for integration tests and MySQL support for runtime and concurrency tests.

There is no user interface or authentication module in the current repository. The system is exposed as HTTP JSON endpoints and is intended to be consumed by a separate client or frontend.

## 2. Technology Stack

| Area | Technology |
|---|---|
| Language | Java 17 |
| Framework | Spring Boot 4.1.2 |
| Web | Spring MVC / `spring-boot-starter-webmvc` |
| Persistence | Spring Data JPA, Hibernate |
| Validation | Jakarta Bean Validation / Hibernate Validator |
| Runtime database | MySQL Connector/J |
| Test database | H2 |
| Build tool | Apache Maven Wrapper |
| Boilerplate reduction | Lombok dependency, although domain classes use explicit constructors/getters/setters |
| Testing | JUnit Jupiter, Spring Boot test starters, MockMvc-style integration tests |

The Maven coordinates are:

- Group ID: `com.prabha`
- Artifact ID: `inventory-order-management`
- Version: `0.0.1-SNAPSHOT`

The compiler and runtime target is Java 17.

## 3. Repository Layout

```text
intelligent-inventory-order-management/
|-- pom.xml                                      Maven dependencies and build configuration
|-- mvnw / mvnw.cmd                             Maven Wrapper launchers
|-- .mvn/wrapper/maven-wrapper.properties      Maven Wrapper version/configuration
|-- HELP.md                                     Generated Spring/Maven reference notes
|-- PROJECT_OVERVIEW.md                         This project-wide documentation
|-- src/main/
|   |-- java/com/prabha/inventory/
|   |   |-- InventoryOrderManagementApplication.java
|   |   |-- product/
|   |   |-- inventory/
|   |   |-- order/
|   |   `-- payment/
|   `-- resources/
|       |-- application.properties
|       `-- application-local.properties
|-- src/test/
|   |-- java/com/prabha/inventory/
|   `-- resources/
|       |-- application-test.properties
|       `-- application-mysql-test.properties
|-- target/                                      Generated build/test output; ignored by Git
|-- .gitignore
`-- .gitattributes
```

The main Java code contains 54 application/testable domain classes across four packages:

- `product`: catalog
- `inventory`: stock and audit history
- `order`: order lifecycle and reservation
- `payment`: payment processing and idempotency

Generated `target/` content is not source and is excluded by `.gitignore`.

## 4. Application Entry Point

`InventoryOrderManagementApplication` is annotated with `@SpringBootApplication` and starts the application through `SpringApplication.run(...)`.

Spring component scanning begins at `com.prabha.inventory`, covering all controllers, services, repositories, entities, and exception handlers.

The default application name is:

```properties
spring.application.name=inventory-order-management
```

The application has no custom port setting, so Spring Boot's default HTTP port, `8080`, applies unless overridden by a command-line or environment property.

## 5. Database Configuration

### 5.1 Default/Local Profile

The base `application.properties` only defines the application name.

`application-local.properties` configures the MySQL runtime database:

```properties
spring.datasource.url=${DB_URL:jdbc:mysql://localhost:3306/inventory_order_management}
spring.datasource.username=${DB_USERNAME}
spring.datasource.password=${DB_PASSWORD}
spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver
spring.jpa.hibernate.ddl-auto=update
spring.jpa.show-sql=true
```

Configuration values:

| Property/source | Purpose |
|---|---|
| `DB_URL` | Optional JDBC URL; defaults to local MySQL database `inventory_order_management` |
| `DB_USERNAME` | Required MySQL username |
| `DB_PASSWORD` | Required MySQL password |
| `spring.jpa.hibernate.ddl-auto=update` | Hibernate updates the schema on startup |
| `spring.jpa.show-sql=true` | Logs executed SQL |

To explicitly activate local configuration:

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
```

Set credentials before startup:

```powershell
$env:DB_USERNAME="your_database_username"
$env:DB_PASSWORD="your_database_password"
$env:DB_URL="jdbc:mysql://localhost:3306/inventory_order_management"
```

Supply actual credentials locally through environment variables or a local secret manager. Do not put real credentials in this file or commit them to the repository.

No Flyway or Liquibase migrations are present. JPA/Hibernate creates or updates tables at runtime.

### 5.2 H2 Integration-Test Profile

`application-test.properties` configures an in-memory H2 database:

```properties
spring.datasource.url=jdbc:h2:mem:inventory_order_management_test;DB_CLOSE_DELAY=-1
spring.datasource.driver-class-name=org.h2.Driver
spring.datasource.username=sa
spring.datasource.password=
spring.jpa.hibernate.ddl-auto=create-drop
spring.h2.console.enabled=false
```

The test suite uses `create-drop`, producing an isolated schema per test context.

### 5.3 MySQL Concurrency-Test Profile

`application-mysql-test.properties` reads an external test database from environment variables:

```powershell
$env:MYSQL_TEST_URL="your_mysql_test_jdbc_url"
$env:MYSQL_TEST_USERNAME="your_mysql_test_username"
$env:MYSQL_TEST_PASSWORD="your_mysql_test_password"
```

Supply actual test-database credentials locally through environment variables or a local secret manager. Do not commit credentials or use a production database for concurrency tests. The profile uses `spring.jpa.hibernate.ddl-auto=validate`, so the isolated test database schema must already exist. The MySQL concurrency integration test performs explicit cleanup of test records.

## 6. Domain Architecture

The code uses a layered architecture:

```text
HTTP Controller
    -> Request DTO + Jakarta validation
    -> Application service
    -> Spring Data JPA repository
    -> JPA entity
    -> Database
```

Each response is mapped to an immutable-style response DTO rather than exposing JPA entities directly.

Services are marked transactional:

- Read operations use `@Transactional(readOnly = true)`.
- Mutations use `@Transactional`.
- Database row locks are used for stock and order state changes.

## 7. Product Domain

### 7.1 Product Entity

Table: `products`

| Field | Database constraints | Validation |
|---|---|---|
| `id` | Identity primary key | Generated |
| `sku` | `NOT NULL`, unique | `@NotBlank` |
| `name` | `NOT NULL` | `@NotBlank` |
| `description` | Nullable | None |
| `price` | `NOT NULL`, precision 19, scale 2, greater than zero | `@NotNull`, `@DecimalMin(..., inclusive=false)` |
| `active` | `NOT NULL`, defaults to `true` | `@NotNull` |

### 7.2 Product Request and Response

`ProductRequest` contains:

```json
{
  "sku": "SKU-100",
  "name": "Product name",
  "description": "Optional description",
  "price": 19.99,
  "active": true
}
```

`ProductResponse` contains `id`, `sku`, `name`, `description`, `price`, and `active`.

### 7.3 Product Repository

`ProductRepository` extends `JpaRepository<Product, Long>` and provides:

- `existsBySku(String sku)`
- `existsBySkuAndIdNot(String sku, Long id)`

These methods enforce uniqueness at the application level in addition to the database unique constraint.

### 7.4 Product Service Rules

- SKU must not already exist during create.
- SKU must not belong to another product during update.
- A missing product ID causes `ProductNotFoundException`.
- Only active products may be used in order creation.
- Updates replace SKU, name, description, price, and active status.

## 8. Inventory Domain

### 8.1 Inventory Entity

Table: `inventory`

| Field | Constraint/behavior |
|---|---|
| `id` | Identity primary key |
| `product` | Required lazy `ManyToOne` to `products` |
| `quantity` | Required, zero or greater |
| `createdAt` | Set once during `@PrePersist` |
| `updatedAt` | Set during insert and every update |

The table has unique constraint `uk_inventory_product_id` on `product_id`, ensuring at most one inventory record per product. A product can exist before inventory is created.

`Inventory.setQuantity(...)` rejects `null` and negative values.

### 8.2 Inventory Quantity Request

```json
{
  "quantity": 25
}
```

`quantity` is required and cannot be negative. Stock reservation operations additionally require quantities greater than zero.

### 8.3 Inventory Repository

`InventoryRepository` provides:

- Standard JPA CRUD operations.
- `findByProduct_Id`.
- `existsByProduct_Id`.
- `findByProductIdForUpdate` using `PESSIMISTIC_WRITE`.

The pessimistic write lock serializes concurrent stock adjustments and reservations for the same inventory row.

### 8.4 Inventory Responses

`InventoryResponse` includes:

- `id`
- `productId`
- `quantity`
- `createdAt`
- `updatedAt`

`InventoryTransactionResponse` includes:

- `id`
- `productId`
- `quantityBefore`
- `quantityAfter`
- `quantityChanged`
- `transactionType`
- `referenceType`
- `referenceId`
- `reason`
- `createdAt`

### 8.5 Inventory Transaction Entity

Table: `inventory_transactions`

Each transaction is immutable from the perspective of JPA updates:

- Quantity fields are `updatable=false`.
- Transaction type and reason are `updatable=false`.
- Reference fields are `updatable=false`.
- It has a composite index on product, descending creation time, and descending ID.

Transaction type values:

| Type | Quantity change |
|---|---|
| `STOCK_ADDED` | Positive |
| `STOCK_UPDATED` | Positive or negative |
| `STOCK_RESERVED` | Negative |
| `STOCK_RELEASED` | Positive |

A transaction constructor rejects zero-change transactions and incompatible transaction/change combinations. Reference type and reference ID must either both be present or both be absent.

The history repository orders records by:

1. `createdAt` descending
2. `id` descending

This makes new and same-timestamp records deterministic.

### 8.6 Inventory Service Rules

- Creating inventory for a missing product throws `InventoryProductNotFoundException`.
- Creating a second inventory record for a product throws `InventoryAlreadyExistsException`.
- Initial positive stock creates a `STOCK_ADDED` audit transaction with reason `INITIAL_STOCK`.
- Initial zero stock creates no audit transaction.
- Manual stock updates create `STOCK_UPDATED` only when quantity actually changes.
- Manual stock updates use reason `MANUAL_ADJUSTMENT`.
- Reservation uses a pessimistic lock and returns `false` if stock is insufficient.
- Successful reservation creates `STOCK_RESERVED` with `referenceType=ORDER` and the order ID.
- Release uses `Math.addExact` and creates `STOCK_RELEASED`.
- `reserveStock` and `releaseStock` reject quantities less than or equal to zero.
- `updateStock` rejects negative quantities before entity persistence.

## 9. Order Domain

### 9.1 Order Entity

Table: `customer_orders`

| Field | Behavior |
|---|---|
| `id` | Identity primary key |
| `status` | `PENDING`, `CONFIRMED`, or `CANCELLED` |
| `totalAmount` | Positive decimal, precision 19, scale 2 |
| `items` | Cascade-all list with orphan removal |
| `createdAt` | Set once on insert |
| `updatedAt` | Refreshed on insert/update |

The order status starts as `PENDING`.

### 9.2 Order Item Entity

Table: `order_items`

Each order item has:

- A required order.
- A required product.
- A positive quantity.
- A positive unit price snapshot.

Unique constraint `uk_order_item_order_product` prevents the same product from appearing more than once in an order.

The unit price is copied from the product at order creation time. If a product price changes later, existing order item prices remain unchanged.

### 9.3 Order Request and Response

Request:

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

`CreateOrderRequest` requires at least one item. Each item requires a positive product ID and positive quantity.

`OrderResponse` contains:

- `id`
- `status`
- `totalAmount`
- `createdAt`
- `updatedAt`
- `items`

Each `OrderItemResponse` contains:

- `productId`
- `quantity`
- `unitPrice`
- `lineTotal`

### 9.4 Order Repository

`OrderRepository` provides:

- Entity graph loading for items and products.
- `findWithItemsById`.
- Pessimistic `findByIdForUpdate`.

Pessimistic locking protects order confirmation, cancellation, and payment processing against concurrent state transitions.

### 9.5 Order Creation Flow

1. Validate that the request is non-null and has at least one item.
2. Reject missing or non-positive product IDs.
3. Reject missing or non-positive quantities.
4. Reject duplicate product IDs.
5. Load every product and reject any inactive or missing product.
6. Calculate `totalAmount` from each product's current price.
7. Create an order with `PENDING` status.
8. Add order items and snapshot each current unit price.
9. Flush the order and items to obtain the order ID.
10. Sort reservation requests by product ID for deterministic lock acquisition.
11. Reserve stock one item at a time using pessimistic inventory locks.
12. If any reservation fails, throw `InsufficientStockException`.

Spring transaction rollback removes the order and restores prior reservations if any later inventory operation fails.

For a multi-item order, reservations are processed in sorted product-ID order. This plus pessimistic row locks reduces deadlock risk in concurrent operations.

### 9.6 Order Status Rules

| Current status | Create payment | Confirm | Cancel |
|---|---|---|---|
| `PENDING` | Allowed | Allowed after success | Allowed |
| `CONFIRMED` | Rejected | Rejected | Rejected |
| `CANCELLED` | Rejected | Rejected | Idempotent return |

Canceling an already-cancelled order returns the existing order and does not release stock twice.

A confirmed order cannot be canceled and stock is not restored.

### 9.7 Cancellation Flow

1. Lock the order row.
2. If cancelled, return it immediately.
3. Reject cancellation if it is not pending.
4. Sort order items by product ID.
5. Release stock for each item.
6. Record a `STOCK_RELEASED` transaction.
7. Set order status to `CANCELLED`.

Public cancellation uses release reason `ORDER_CANCELLED`.

Payment failure cancellation uses release reason `PAYMENT_FAILED`.

## 10. Payment Domain

### 10.1 Payment Entity

Table: `payments`

Unique constraints:

- `uk_payment_order_id`: one payment per order.
- `uk_payment_idempotency_key`: one payment processing identity per key.

| Field | Constraint/behavior |
|---|---|
| `id` | Identity primary key |
| `order` | Required one-to-one relation |
| `amount` | Positive decimal snapshot of order total |
| `status` | `SUCCESS` or `FAILURE` |
| `idempotencyKey` | Required, 1-100 characters |
| `failureCode` | `SIMULATED_FAILURE` for failure, null for success |
| `createdAt` | Set on insert |
| `processedAt` | Set on insert |

### 10.2 Process-Payment Request

Header:

```text
Idempotency-Key: unique-payment-key
```

Body:

```json
{
  "simulatedOutcome": "SUCCESS"
}
```

Accepted simulated outcomes:

- `SUCCESS`
- `FAILURE`

Any other string is rejected as malformed or invalid.

### 10.3 Payment Response

`PaymentResponse` contains:

- `id`
- `orderId`
- `amount`
- `status`
- `createdAt`
- `processedAt`

### 10.4 Payment Repository

`PaymentRepository` provides:

- `findByOrder_Id`
- `findByIdempotencyKey`

### 10.5 Payment Processing Rules

`processPayment` validates:

- Order ID is present and positive.
- Idempotency key is present, not blank, and at most 100 characters.
- A simulated outcome is present.

The service first locks the order and then processes the idempotency key.

Idempotency replay behavior:

- Same key, same order, same outcome: replay existing payment and return HTTP `200`.
- Same key for another order: `409 PaymentConflictException`.
- Same key with a different outcome: `409 PaymentConflictException`.

New payment behavior:

- Reject if the order already has a payment.
- Reject if the order is not pending.
- Save and flush the payment.
- `SUCCESS`: confirm the order.
- `FAILURE`: cancel the order and restore inventory.
- Return HTTP `201`.

Payment, order status, and inventory changes happen within a Spring transaction. A failure or rollback can roll back payment and earlier stock releases.

## 11. HTTP API Reference

All examples use `http://localhost:8080`.

### 11.1 Products

Base path: `/api/products`

| Method | Path | Success status | Purpose |
|---|---|---|---|
| `POST` | `/api/products` | `201 Created` | Create product |
| `GET` | `/api/products` | `200 OK` | List all products |
| `GET` | `/api/products/{id}` | `200 OK` | Retrieve product |
| `PUT` | `/api/products/{id}` | `200 OK` | Update product |

Create example:

```powershell
Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/products" `
  -ContentType "application/json" `
  -Body '{"sku":"PHONE-1","name":"Phone","description":"Demo phone","price":499.99,"active":true}'
```

### 11.2 Inventory

Base path: `/api/inventory`

| Method | Path | Success status | Purpose |
|---|---|---|---|
| `POST` | `/api/inventory/{productId}` | `201 Created` | Create inventory |
| `GET` | `/api/inventory/{productId}` | `200 OK` | Retrieve stock |
| `GET` | `/api/inventory/{productId}/transactions` | `200 OK` | Retrieve audit history |
| `PUT` | `/api/inventory/{productId}/stock` | `200 OK` | Manually adjust stock |
| `GET` | `/api/inventory` | `200 OK` | List all inventory |

Create inventory example:

```powershell
Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/inventory/1" `
  -ContentType "application/json" `
  -Body '{"quantity":25}'
```

Retrieve transaction history:

```powershell
Invoke-RestMethod -Method Get -Uri "http://localhost:8080/api/inventory/1/transactions"
```

### 11.3 Orders

Base path: `/api/orders`

| Method | Path | Success status | Purpose |
|---|---|---|---|
| `POST` | `/api/orders` | `201 Created` | Create/reserve an order |
| `GET` | `/api/orders/{id}` | `200 OK` | Retrieve order |
| `GET` | `/api/orders` | `200 OK` | List all orders |
| `POST` | `/api/orders/{id}/cancel` | `200 OK` | Cancel pending order |

Create order example:

```powershell
Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/orders" `
  -ContentType "application/json" `
  -Body '{"items":[{"productId":1,"quantity":2},{"productId":2,"quantity":1}]}'
```

Cancel example:

```powershell
Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/orders/1/cancel"
```

There is no public direct "confirm order" endpoint. Orders are confirmed only after a successful payment.

### 11.4 Payments

| Method | Path | Success status | Purpose |
|---|---|---|---|
| `POST` | `/api/orders/{orderId}/payments` | `201` for new payment, `200` for replay | Process/replay payment |
| `GET` | `/api/payments/{paymentId}` | `200 OK` | Retrieve payment |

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

## 12. Validation and Error Handling

Every domain has a structured error DTO containing:

```json
{
  "message": "Human-readable error",
  "fieldErrors": {}
}
```

### 12.1 Product Errors

| Situation | HTTP status |
|---|---|
| Product not found | `404` |
| Duplicate SKU | `409` |
| Bean-validation failure | `400` |

### 12.2 Inventory Errors

| Situation | HTTP status |
|---|---|
| Product not found for inventory | `404` |
| Inventory not found | `404` |
| Inventory already exists | `409` |
| Validation failure | `400` |
| Product-ID unique database constraint | `409` |
| Other database integrity failure | `500` |

### 12.3 Order Errors

| Situation | HTTP status |
|---|---|
| Order, product, or inventory not found | `404` |
| Insufficient stock | `409` |
| Inactive product | `409` |
| Invalid order state | `409` |
| Duplicate product in request | `400` |
| Illegal argument or malformed service request | `400` |
| Bean-validation failure | `400` |

### 12.4 Payment Errors

| Situation | HTTP status |
|---|---|
| Payment, order, or inventory not found | `404` |
| Payment conflict or invalid order state | `409` |
| Missing/invalid key, malformed JSON, or invalid outcome | `400` |
| Bean-validation failure | `400` |
| Unique payment/key constraint violation | `409` |
| Other database integrity failure | `500` |

Exception handlers are scoped to controllers and use `@RestControllerAdvice(assignableTypes=...)` so domain-specific JSON responses are returned.

Payment invalid-request handling intentionally gives a generic `"Invalid payment request."` message instead of exposing an exception's raw details.

## 13. Concurrency and Transaction Behavior

### 13.1 Pessimistic Stock Locking

`InventoryRepository.findByProductIdForUpdate` uses `PESSIMISTIC_WRITE`. It prevents two transactions from changing the same inventory row concurrently.

Concurrent order placement for the last unit allows only one successful `201`; the other receives `409 InsufficientStockException`.

### 13.2 Pessimistic Order Locking

`OrderRepository.findByIdForUpdate` locks the order row during payment-related operations.

This prevents concurrent payment attempts or state changes from producing inconsistent results.

### 13.3 Payment Idempotency

The idempotency key is validated, indexed by a unique database constraint, and checked through `findByIdempotencyKey`.

Concurrent requests with the same key should create one payment and replay the same result:

- New request: `201 Created`.
- Replay: `200 OK`.

Concurrent requests with different keys for the same order permit only one payment; the second receives a conflict.

### 13.4 Transaction Rollback

Spring transactions back the following:

- Order creation and reservation
- Cancellation and stock release
- Payment, order status, and stock outcome
- Inventory adjustments and audit records

If an exception occurs after a partial operation, JPA changes and stock/audit inserts are rolled back.

## 14. Data Model Summary

```text
PRODUCT 1 ---- 0..1 INVENTORY
   |
   +----------* ORDER_ITEM *----------1 ORDER
   |
   `----------* INVENTORY_TRANSACTION

ORDER 1 ---------- 0..1 PAYMENT
```

### Table/Entity Summary

| JPA entity | Table | Key relationships |
|---|---|---|
| `Product` | `products` | Referenced by inventory, order items, and transactions |
| `Inventory` | `inventory` | At most one record per product; a product may have none |
| `InventoryTransaction` | `inventory_transactions` | Audit records associated with a product |
| `Order` | `customer_orders` | Contains order items and may have one payment |
| `OrderItem` | `order_items` | Links an order to a product and snapshots unit price |
| `Payment` | `payments` | At most one payment per order; each payment belongs to one order |

No direct foreign-key class exists for a customer/user, so the current order model does not associate orders with an authenticated customer.

## 15. Test Configuration

The test setup uses Spring context integration tests and H2 by default.

Many tests use `@SpringBootTest`, `@ActiveProfiles("test")` or equivalent test configuration, transactional test cleanup, repositories, MockMvc, and concurrency latches.

### 15.1 Application Context Test

`InventoryOrderManagementApplicationTests.contextLoads()` verifies that the Spring application context starts successfully.

### 15.2 Product Tests

Coverage includes:

- Product creation
- Duplicate SKU rejection
- Invalid price rejection
- Product listing
- Product retrieval
- Missing product `404`
- Product update
- Duplicate SKU during update

### 15.3 Inventory Tests

Coverage includes:

- Inventory creation
- Missing product rejection
- Duplicate inventory rejection
- Database unique-constraint mapping
- Inventory retrieval
- Missing inventory `404`
- Stock updates
- Created/updated timestamps
- Negative quantity validation
- Entity/service validation safeguards
- Listing inventory

### 15.4 Inventory Transaction Tests

Coverage includes:

- Initial positive stock audit
- Zero stock with no audit
- Empty history
- Missing product history
- Transaction field mapping
- Stock increase/decrease audit
- No audit for unchanged quantity
- Transaction product isolation
- Descending timestamp/ID ordering

### 15.5 Order Tests

Coverage includes:

- Successful pending order creation
- Price snapshot preservation
- Missing product
- Missing inventory
- Inactive and duplicate products
- Insufficient stock
- Rollback across multi-item reservations
- Cancellation and stock restoration
- Cancel-called-twice protection
- Confirmed-order cancellation rejection
- Invalid order quantities
- Concurrent last-unit reservation

### 15.6 Payment Tests

Coverage includes:

- Successful payment and order confirmation
- Failed payment and stock restoration
- Idempotent replay
- Same key with different outcome
- Different key for an already-paid order
- Payments for confirmed/cancelled orders
- Rollback during cancellation failure
- Payment retrieval
- Missing key and invalid outcome
- Concurrent same-key replay
- Concurrent different-key conflict

### 15.7 MySQL Concurrency Test

`MySqlOrderConcurrencyIT`:

- Uses random port and `mysql-test` profile.
- Requires MySQL environment variables.
- Uses two HTTP clients and latches.
- Ensures exactly one concurrent order succeeds.
- Ensures exactly one request fails with insufficient stock.
- Verifies only one order/order item is persisted.
- Verifies inventory reaches zero.
- Performs data cleanup based on a baseline.

The test is an integration test (`IT`) and may not execute under a default Surefire `*Test` pattern unless the build is configured to include it or it is run explicitly.

## 16. Build and Run Commands

### 16.1 Build

Windows:

```powershell
.\mvnw.cmd clean package
```

Linux/macOS or an environment with a Unix wrapper:

```bash
./mvnw clean package
```

This:

1. Cleans `target/`.
2. Compiles main and test Java.
3. Runs Maven Surefire tests.
4. Builds an executable Spring Boot artifact.

### 16.2 Run Tests

```powershell
.\mvnw.cmd test
```

Run one test class:

```powershell
.\mvnw.cmd -Dtest=OrderControllerIntegrationTests test
```

Run the MySQL integration test only when MySQL environment variables and schema are prepared:

```powershell
.\mvnw.cmd -Dtest=MySqlOrderConcurrencyIT test
```

### 16.3 Run the Application

With MySQL:

```powershell
$env:DB_USERNAME="your_database_username"
$env:DB_PASSWORD="your_database_password"
$env:DB_URL="jdbc:mysql://localhost:3306/inventory_order_management"
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
```

Without activating `local`, `application.properties` is the effective configuration and no MySQL datasource values are provided; runtime startup will expect a datasource or environment/profile override.

### 16.4 Run as Packaged JAR

```powershell
.\mvnw.cmd clean package
java -jar target/inventory-order-management-0.0.1-SNAPSHOT.jar --spring.profiles.active=local
```

The exact JAR name may be confirmed in `target/` after packaging.

## 17. Maven Dependencies

Runtime dependencies:

- `spring-boot-starter-data-jpa`
- `spring-boot-starter-validation`
- `spring-boot-starter-webmvc`
- `mysql-connector-j`
- `lombok`

Test dependencies/scopes:

- `h2`
- `spring-boot-starter-data-jpa-test`
- `spring-boot-starter-validation-test`
- `spring-boot-starter-webmvc-test`

The build config explicitly declares Lombok annotation processor paths for both main compilation and test compilation.

## 18. Repository and Source-Management Details

At the time this overview was created:

- Current branch: `master`
- The repository root contains untracked source/configuration files in the observed environment.
- `target/` is ignored.
- IDE metadata and Maven/Gradle build directories are excluded.
- `.DS_Store`, Windows thumbnail database, temporary files, logs, and backup files are excluded.

No Dockerfile or Docker Compose file is present.

No CI workflow directory (`.github/workflows`) is present in the repository listing.

No OpenAPI/Swagger dependency or static API specification is present.

No migration framework or seed SQL is present.

No frontend module or package manifest is present.

## 19. Security and Operational Considerations

The current code is a functional backend prototype and intentionally omits:

- Authentication
- Authorization
- Roles and permissions
- HTTPS configuration
- Rate limiting
- API keys
- Multi-tenancy
- Customer/account entity
- External payment gateway
- Real payment credentials
- Durable outbox or distributed transaction mechanism
- Distributed idempotency store
- Auditing identity (who made a change)
- Metrics, tracing, and health/custom operational endpoints
- Cache
- Message queue
- Retry framework
- Centralized logging setup
- API versioning
- Pagination

`PaymentStatus` is simulated; it does not call an external payment provider.

The system is database-transaction oriented and suitable for a single relational database deployment. It does not include distributed workflow or event-sourcing infrastructure.

## 20. Known Current Behavior and Constraints

- At most one inventory record per product is enforced; a product may have none.
- The same product cannot appear twice in an order.
- An order item preserves the product price at order time.
- Stock can be created or manually updated before an order.
- Creating an order reserves stock only after persisting the order.
- Insufficient stock causes transactional rollback.
- Canceling a confirmed order is rejected.
- Canceling an already-cancelled order is safe and idempotent.
- A failed payment cancels a pending order and restores every reserved item.
- A successful payment confirms the order and leaves stock reserved.
- Only one payment is allowed per order.
- Idempotency replay is based on key, outcome, and order identity.
- Pessimistic locks coordinate stock and order state transitions.
- Hibernate `ddl-auto=update` is used locally and `create-drop` for H2 tests.
- MySQL concurrency tests require a separate preconfigured/test database.
- There is no pagination for product, inventory, order, or transaction lists.
- Transaction history is ordered newest first, then by descending ID.
- Product/stock/order/payment APIs use JSON only in the implemented REST controllers.
- There is no end-to-end UI.

## 21. Complete Source Structure

```text
src/main/java/com/prabha/inventory/
|-- InventoryOrderManagementApplication.java
|-- product/
|   |-- controller/
|   |   |-- ProductController.java
|   |   `-- ProductExceptionHandler.java
|   |-- dto/
|   |   |-- ApiErrorResponse.java
|   |   |-- ProductRequest.java
|   |   `-- ProductResponse.java
|   |-- entity/
|   |   `-- Product.java
|   |-- repository/
|   |   `-- ProductRepository.java
|   `-- service/
|       |-- DuplicateSkuException.java
|       |-- ProductNotFoundException.java
|       `-- ProductService.java
|-- inventory/
|   |-- controller/
|   |   |-- InventoryController.java
|   |   `-- InventoryExceptionHandler.java
|   |-- dto/
|   |   |-- InventoryErrorResponse.java
|   |   |-- InventoryQuantityRequest.java
|   |   |-- InventoryResponse.java
|   |   `-- InventoryTransactionResponse.java
|   |-- entity/
|   |   |-- Inventory.java
|   |   |-- InventoryTransaction.java
|   |   `-- InventoryTransactionType.java
|   |-- repository/
|   |   |-- InventoryRepository.java
|   |   `-- InventoryTransactionRepository.java
|   `-- service/
|       |-- InventoryAlreadyExistsException.java
|       |-- InventoryNotFoundException.java
|       |-- InventoryProductNotFoundException.java
|       `-- InventoryService.java
|-- order/
|   |-- controller/
|   |   |-- OrderController.java
|   |   `-- OrderExceptionHandler.java
|   |-- dto/
|   |   |-- CreateOrderItemRequest.java
|   |   |-- CreateOrderRequest.java
|   |   |-- OrderErrorResponse.java
|   |   |-- OrderItemResponse.java
|   |   `-- OrderResponse.java
|   |-- entity/
|   |   |-- Order.java
|   |   |-- OrderItem.java
|   |   `-- OrderStatus.java
|   |-- repository/
|   |   `-- OrderRepository.java
|   `-- service/
|       |-- DuplicateOrderProductException.java
|       |-- InactiveProductException.java
|       |-- InsufficientStockException.java
|       |-- InvalidOrderStateException.java
|       |-- OrderNotFoundException.java
|       `-- OrderService.java
`-- payment/
    |-- controller/
    |   |-- PaymentController.java
    |   `-- PaymentExceptionHandler.java
    |-- dto/
    |   |-- PaymentErrorResponse.java
    |   |-- PaymentResponse.java
    |   `-- ProcessPaymentRequest.java
    |-- entity/
    |   |-- Payment.java
    |   `-- PaymentStatus.java
    |-- repository/
    |   `-- PaymentRepository.java
    `-- service/
        |-- PaymentConflictException.java
        |-- PaymentNotFoundException.java
        `-- PaymentService.java
```
