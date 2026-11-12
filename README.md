# Inventory & Order Management System

A REST API for a small leather accessories business that sells wallets, belts, bags and passport covers.
It manages **products, categories, customers and orders**, keeps **stock** correct (even when orders
arrive at the same time), stores **product images** on disk, and supports **search, filtering,
pagination and sorting**.

Built with Java 21, Spring Boot 3, Spring Data JPA / Hibernate and PostgreSQL. There is no frontend:
everything can be tested in **Swagger UI** or **Postman**.

---

## Contents

1. [Technology stack](#1-technology-stack)
2. [Features](#2-features)
3. [Architecture](#3-architecture)
4. [Entity relationship diagram](#4-entity-relationship-diagram)
5. [Database setup (macOS)](#5-database-setup-macos)
6. [Installation on macOS](#6-installation-on-macos)
7. [Running the backend](#7-running-the-backend)
8. [Swagger UI](#8-swagger-ui)
9. [API endpoints](#9-api-endpoints)
10. [Sample requests and responses](#10-sample-requests-and-responses)
11. [Uploading product images](#11-uploading-product-images)
12. [Pagination and sorting](#12-pagination-and-sorting)
13. [Orders, stock and transactions](#13-orders-stock-and-transactions)
14. [Error format](#14-error-format)
15. [Running the tests](#15-running-the-tests)
16. [Configuration](#16-configuration)
17. [University Requirements Compliance Checklist](#17-university-requirements-compliance-checklist)
18. [Midterm Assignment Checklist](#18-midterm-assignment-checklist)

---

## 1. Technology stack

| Purpose | Technology |
|---|---|
| Language | Java 21 |
| Framework | Spring Boot 3.3.5 (Spring Web, Spring Data JPA, Validation) |
| ORM | Hibernate 6 |
| Database | PostgreSQL (main), H2 in PostgreSQL mode (tests only) |
| Validation | Jakarta Bean Validation |
| API docs | springdoc-openapi 2.6 (Swagger UI) |
| Build | Maven |
| Tests | JUnit 5, Mockito, AssertJ, Spring Boot Test, MockMvc |
| File storage | Local filesystem (`uploads/`) |

No Lombok, no field injection, no extra infrastructure.

## 2. Features

- CRUD for products, categories, customers and orders
- Orders with many products (Order ⟷ Product many-to-many through `OrderItem`)
- Customer wishlists: favourite products (a real `@ManyToMany` with a join table) and a "most popular products" report
- Stock tracking: stock is deducted when an order is placed and restored when it is cancelled
- **No overselling** under concurrent orders (row locks + optimistic versioning)
- Order status lifecycle with clear, enforced transitions
- Product image upload (JPG/JPEG/PNG, max 5 MB) saved to disk, path stored in PostgreSQL, image downloadable
- Product search: name, category, price range, "in stock only"
- Low-stock report and manual stock adjustment
- Customer spending report and "high-value orders" report (custom JPQL)
- Server-side pagination and sorting with a whitelist of sort fields
- Bean validation on every request DTO + structured JSON errors (400, 404, 405, 409, 413, 415, 500)
- Swagger UI with a working file-upload form, plus a plain HTML upload page (`/upload.html`)
- 90+ automated tests

## 3. Architecture

Strict layered architecture. Each layer only talks to the layer below it.

```text
HTTP request
   │
   ▼
controller/   @RestController – maps URLs, validates input (@Valid), returns DTOs + status codes
   │                           (never touches repositories or entities' persistence)
   ▼
service/      @Service – business rules, @Transactional boundaries, entity ⇄ DTO mapping
   │
   ▼
repository/   @Repository, extends JpaRepository – database access (derived + @Query methods)
   │
   ▼
entity/       @Entity – JPA mapping of the 5 tables
```

```text
src/main/java/com/example/inventory/
├── InventoryApplication.java
├── controller/   ProductController, CategoryController, CustomerController, OrderController
├── service/      ProductService, CategoryService, CustomerService, OrderService,
│                 FileStorageService
├── repository/   ProductRepository, CategoryRepository, CustomerRepository,
│                 OrderRepository, OrderItemRepository
├── entity/       Product, Category, Customer, Order, OrderItem, OrderStatus
├── dto/request/  ProductRequest, CategoryRequest, CustomerRequest, OrderRequest, OrderItemRequest,
│                 OrderStatusUpdateRequest, StockAdjustmentRequest, PageParams
├── dto/response/ ProductResponse, CategoryResponse, CustomerResponse, CustomerSpendingResponse,
│                 OrderResponse, OrderItemResponse, ImageUploadResponse, PageResponse, ErrorResponse,
│                 PopularProductResponse
├── exception/    GlobalExceptionHandler, ResourceNotFoundException, BusinessException,
│                 BadRequestException, FileStorageException
├── config/       OpenApiConfig, AppConfig
└── util/         PageableFactory (stateless helper, not a Spring bean)

src/main/resources/
├── application.properties, schema.sql, data.sql
└── static/upload.html   plain HTML form with enctype="multipart/form-data"
```

Every class in `controller/`, `service/`, `repository/` and `config/` carries its stereotype annotation
(`@RestController`, `@Service`, `@Repository`, `@Configuration`). The only helper without one,
`PageableFactory`, lives in `util/` for exactly that reason.

Design decisions:

- **Constructor injection only.** Every dependency is a `final` field set in the constructor.
- **DTOs everywhere.** Entities never leave the service layer, so there is no JSON recursion and no
  accidental exposure of internal fields (like `version`).
- **No lazy-loading errors.** `spring.jpa.open-in-view=false`; all mapping to DTOs happens inside
  `@Transactional` service methods. `hibernate.default_batch_fetch_size=50` and an `@EntityGraph`
  on `OrderRepository.findWithDetailsById` avoid N+1 queries.
- **All `@ManyToOne` are `LAZY`.** Collections (`@OneToMany`, `@ManyToMany`) are lazy by default.
- **Cascades only where it makes sense:** `Order → OrderItem` uses `CascadeType.ALL` + `orphanRemoval`
  (items belong to the order). Categories, products and customers are *never* deleted by cascade;
  the service refuses to delete them while they are still in use (HTTP 409).
- **Money is `BigDecimal`** (`NUMERIC(12,2)` in the database). `OrderItem.unitPrice` stores the price at
  the time of purchase, so later price changes do not alter old orders.

## 4. Entity relationship diagram

```mermaid
erDiagram
    CATEGORIES ||--o{ PRODUCTS : "has"
    CUSTOMERS  ||--o{ ORDERS : "places"
    ORDERS     ||--|{ ORDER_ITEMS : "contains"
    PRODUCTS   ||--o{ ORDER_ITEMS : "appears in"
    CUSTOMERS  ||--o{ CUSTOMER_FAVORITE_PRODUCTS : "favourites"
    PRODUCTS   ||--o{ CUSTOMER_FAVORITE_PRODUCTS : "favourited by"

    CATEGORIES {
        bigint id PK
        varchar name UK
        varchar description
    }
    PRODUCTS {
        bigint id PK
        varchar name
        varchar description
        numeric price
        int stock_quantity
        varchar image_path
        bigint version
        bigint category_id FK
    }
    CUSTOMERS {
        bigint id PK
        varchar first_name
        varchar last_name
        varchar email UK
        varchar phone
    }
    ORDERS {
        bigint id PK
        bigint customer_id FK
        timestamp order_date
        varchar status
        numeric total_amount
    }
    ORDER_ITEMS {
        bigint id PK
        bigint order_id FK
        bigint product_id FK
        int quantity
        numeric unit_price
    }
    CUSTOMER_FAVORITE_PRODUCTS {
        bigint customer_id PK, FK
        bigint product_id PK, FK
    }
```

| Relationship | Mapping | Where |
|---|---|---|
| Category → Product | `@OneToMany(mappedBy = "category")` | `Category.products` |
| Product → Category | `@ManyToOne(fetch = LAZY)` + `@JoinColumn(category_id)` | `Product.category` |
| Customer → Order | `@OneToMany(mappedBy = "customer")` | `Customer.orders` |
| Order → Customer | `@ManyToOne(fetch = LAZY)` + `@JoinColumn(customer_id)` | `Order.customer` |
| Order → OrderItem | `@OneToMany(mappedBy = "order", cascade = ALL, orphanRemoval = true)` | `Order.items` |
| OrderItem → Order | `@ManyToOne(fetch = LAZY)` | `OrderItem.order` |
| OrderItem → Product | `@ManyToOne(fetch = LAZY)` | `OrderItem.product` |
| Order ⟷ Product | many-to-many **through** the `OrderItem` join entity | `order_items` table |
| Customer ⟷ Product (favourites) | **`@ManyToMany`** + `@JoinTable(customer_favorite_products)`, owning side | `Customer.favoriteProducts` |
| Product ⟷ Customer (favourites) | **`@ManyToMany(mappedBy = "favoriteProducts")`**, inverse side | `Product.favoredBy` |

So the model uses three relationship types: `@OneToMany`, `@ManyToOne` and `@ManyToMany`.
Orders use a join *entity* (`OrderItem`) because each line needs extra columns (quantity, unit price);
favourites use a plain `@ManyToMany` because the link itself has no extra data.

## 5. Database setup (macOS)

Install and start PostgreSQL with Homebrew:

```bash
brew install postgresql@16
brew services start postgresql@16
```

Create a database and a user (run once):

```bash
psql postgres
```

```sql
CREATE USER inventory_user WITH PASSWORD 'change_me';
CREATE DATABASE inventory_db OWNER inventory_user;
\q
```

**You do not need to create tables.** On startup the app runs:

- `src/main/resources/schema.sql` – `CREATE TABLE IF NOT EXISTS ...` (never drops or changes existing data)
- `src/main/resources/data.sql` – sample categories, 7 products, 3 customers and a few favourites; every insert is
  guarded by `WHERE NOT EXISTS`, so restarting the app never creates duplicates

Hibernate runs with `ddl-auto=validate`: it only checks that the entities match the tables and never
modifies the schema. To skip the SQL scripts entirely set `DB_INIT_MODE=never`.

## 6. Installation on macOS

```bash
# Java 21 and Maven
brew install openjdk@21 maven
sudo ln -sfn /opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk /Library/Java/JavaVirtualMachines/openjdk-21.jdk
java -version   # should print 21
mvn -version

# Get the project
git clone <your-repo-url> inventory-management-system
cd inventory-management-system

# Configure the database connection
cp .env.example .env
# edit .env and set DB_USERNAME / DB_PASSWORD to the values from step 5
```

(On Intel Macs Homebrew lives in `/usr/local` instead of `/opt/homebrew`.)

## 7. Running the backend

```bash
mvn spring-boot:run
```

or build a jar first:

```bash
mvn clean package
java -jar target/inventory-management-system-1.0.0.jar
```

The API runs at `http://localhost:8080`. Quick check:

```bash
curl http://localhost:8080/api/products
```

If port 8080 is already used by another program ("Port 8080 was already in use"), pick another port
for one run with `SERVER_PORT=8081 mvn spring-boot:run`, or set `SERVER_PORT` in `.env`.

## 8. Swagger UI

Open **http://localhost:8080/swagger-ui/index.html**

- All endpoints are grouped by tag (Products, Categories, Customers, Orders).
- Click an endpoint → **Try it out** → fill in the fields → **Execute**.
- Raw OpenAPI JSON: http://localhost:8080/v3/api-docs

## 9. API endpoints

### Products

| Method | URL | Description | Success |
|---|---|---|---|
| GET | `/api/products` | List (paginated). Optional `categoryId` or `name` filter | 200 |
| GET | `/api/products/{id}` | Get one product | 200 |
| POST | `/api/products` | Create product | 201 |
| PUT | `/api/products/{id}` | Update product | 200 |
| DELETE | `/api/products/{id}` | Delete product (409 if used in orders) | 204 |
| GET | `/api/products/search` | Search by `name`, `categoryId`, `minPrice`, `maxPrice`, `inStock` | 200 |
| GET | `/api/products/low-stock?threshold=5` | Products with stock ≤ threshold | 200 |
| GET | `/api/products/popular` | Products ranked by how many customers favourited them | 200 |
| PATCH | `/api/products/{id}/stock` | Add/remove stock: `{"adjustment": 10}` | 200 |
| POST | `/api/products/{id}/image` | Upload image (multipart field `file`) | 201 |
| GET | `/api/products/{id}/image` | Download/display image | 200 |

### Categories

| Method | URL | Description | Success |
|---|---|---|---|
| GET | `/api/categories` | List (paginated) | 200 |
| GET | `/api/categories/{id}` | Get one | 200 |
| GET | `/api/categories/{id}/products` | All products of a category | 200 |
| POST | `/api/categories` | Create (name must be unique) | 201 |
| PUT | `/api/categories/{id}` | Update | 200 |
| DELETE | `/api/categories/{id}` | Delete (409 if it has products) | 204 |

### Customers

| Method | URL | Description | Success |
|---|---|---|---|
| GET | `/api/customers` | List (paginated). Optional `lastName` filter | 200 |
| GET | `/api/customers/{id}` | Get one | 200 |
| GET | `/api/customers/{id}/spending` | Total spent + order count (cancelled excluded) | 200 |
| POST | `/api/customers` | Create (email must be valid and unique) | 201 |
| PUT | `/api/customers/{id}` | Update | 200 |
| DELETE | `/api/customers/{id}` | Delete (409 if they have orders) | 204 |
| GET | `/api/customers/{id}/favorites` | Favourite products (paginated + sorted) | 200 |
| PUT | `/api/customers/{id}/favorites/{productId}` | Add a favourite (idempotent) | 204 |
| DELETE | `/api/customers/{id}/favorites/{productId}` | Remove a favourite (404 if not a favourite) | 204 |

### Orders

| Method | URL | Description | Success |
|---|---|---|---|
| GET | `/api/orders` | List (paginated). Optional `status`, `customerId` | 200 |
| GET | `/api/orders/{id}` | Get one with items | 200 |
| GET | `/api/orders/high-value?minTotal=100` | Orders with total ≥ minTotal | 200 |
| POST | `/api/orders` | Place order (stock checked + deducted atomically) | 201 |
| PUT | `/api/orders/{id}/status` | Change status `{"status": "CONFIRMED"}` | 200 |
| DELETE | `/api/orders/{id}` | Delete order (see rules in section 13) | 204 |

## 10. Sample requests and responses

### Create a category

```bash
curl -X POST http://localhost:8080/api/categories \
  -H "Content-Type: application/json" \
  -d '{"name": "Key Holders", "description": "Leather key rings and holders"}'
```

```json
{ "id": 5, "name": "Key Holders", "description": "Leather key rings and holders" }
```

### Create a product

```bash
curl -X POST http://localhost:8080/api/products \
  -H "Content-Type: application/json" \
  -d '{"name": "Zip Wallet", "description": "Wallet with zip coin pocket",
       "price": 55.00, "stockQuantity": 12, "categoryId": 1}'
```

```json
{
  "id": 8,
  "name": "Zip Wallet",
  "description": "Wallet with zip coin pocket",
  "price": 55.00,
  "stockQuantity": 12,
  "imagePath": null,
  "imageUrl": null,
  "categoryId": 1,
  "categoryName": "Wallets"
}
```

### Create a customer

```bash
curl -X POST http://localhost:8080/api/customers \
  -H "Content-Type: application/json" \
  -d '{"firstName": "Luka", "lastName": "Gelashvili", "email": "luka@example.com", "phone": "+995555777888"}'
```

```json
{ "id": 4, "firstName": "Luka", "lastName": "Gelashvili", "email": "luka@example.com", "phone": "+995555777888" }
```

### Place an order

```bash
curl -X POST http://localhost:8080/api/orders \
  -H "Content-Type: application/json" \
  -d '{"customerId": 1, "items": [
        {"productId": 1, "quantity": 2},
        {"productId": 3, "quantity": 1}]}'
```

```json
{
  "id": 1,
  "customerId": 1,
  "customerName": "Nino Beridze",
  "orderDate": "2026-11-12T10:15:30.123456",
  "status": "PENDING",
  "totalAmount": 129.90,
  "items": [
    { "id": 1, "productId": 1, "productName": "Classic Bifold Wallet", "quantity": 2, "unitPrice": 45.00, "lineTotal": 90.00 },
    { "id": 2, "productId": 3, "productName": "Brown Dress Belt", "quantity": 1, "unitPrice": 39.90, "lineTotal": 39.90 }
  ]
}
```

### Change order status

```bash
curl -X PUT http://localhost:8080/api/orders/1/status \
  -H "Content-Type: application/json" -d '{"status": "CANCELLED"}'
```

### Order with too little stock → 409

```json
{
  "timestamp": "2026-11-12T10:16:02.511",
  "status": 409,
  "error": "Conflict",
  "message": "Insufficient stock for 'Leather Tote Bag' (id 5): requested 50, available 8",
  "path": "/api/orders"
}
```

### Invalid product → 400

```bash
curl -X POST http://localhost:8080/api/products \
  -H "Content-Type: application/json" \
  -d '{"name": "", "price": 0, "stockQuantity": -1, "categoryId": 1}'
```

```json
{
  "timestamp": "2026-11-12T10:17:44.020",
  "status": 400,
  "error": "Bad Request",
  "message": "Validation failed",
  "path": "/api/products",
  "fieldErrors": [
    { "field": "name", "rejectedValue": "", "message": "Product name cannot be blank" },
    { "field": "price", "rejectedValue": 0, "message": "Price must be greater than zero" },
    { "field": "stockQuantity", "rejectedValue": -1, "message": "Stock quantity cannot be negative" }
  ]
}
```

## 11. Uploading product images

Rules (implemented in `FileStorageService`):

- Field name: **`file`**, request type `multipart/form-data`
- Allowed: `.jpg`, `.jpeg`, `.png` with content type `image/jpeg` or `image/png`
- The file's first bytes must really be a JPEG/PNG signature (a renamed `.exe` is rejected)
- Max size **5 MB** (`spring.servlet.multipart.max-file-size`); bigger files get HTTP 413
- Saved as `uploads/products/<random-UUID>.<ext>`; the client's file name is never used on disk
- Paths are normalised and checked to stay inside `uploads/` (no path traversal)
- The folder is created automatically on startup
- The **relative path** (e.g. `products/0b6e...e1.png`) is stored in `products.image_path`
- Uploading a new image replaces the old file; if the database update fails, the new file is removed

### With Swagger UI

1. Open http://localhost:8080/swagger-ui/index.html
2. Expand **Products → POST /api/products/{id}/image** → **Try it out**
3. Enter the product `id` (e.g. `1`)
4. Click **Choose File** next to `file` and pick a JPG or PNG
5. Click **Execute** → response `201`:

```json
{
  "productId": 1,
  "imagePath": "products/0b6e5d0c-7e0b-4f43-9d0f-6c2a3c4d5e6f.png",
  "imageUrl": "/api/products/1/image",
  "contentType": "image/png",
  "sizeBytes": 48213
}
```

6. Open http://localhost:8080/api/products/1/image in the browser to see the image.

### With the HTML upload form (`enctype="multipart/form-data"`)

1. Start the app and open http://localhost:8080/upload.html
2. Enter the product id, choose a JPG/PNG, click **Upload**
3. The browser submits a classic `<form method="post" enctype="multipart/form-data">` with the field
   `file`; the JSON response with `imagePath` is shown

The page is `src/main/resources/static/upload.html`.

### With Postman

1. New request: **POST** `http://localhost:8080/api/products/1/image`
2. **Body** tab → choose **form-data**
3. Add a key named `file`, change its type from *Text* to **File** (dropdown on the right of the key)
4. Select your image as the value → **Send**
5. View it: **GET** `http://localhost:8080/api/products/1/image`

### With curl

```bash
curl -X POST http://localhost:8080/api/products/1/image -F "file=@/path/to/wallet.png"
curl http://localhost:8080/api/products/1/image --output downloaded.png
```

## 12. Pagination and sorting

All list endpoints accept:

| Parameter | Default | Rules |
|---|---|---|
| `page` | `0` | ≥ 0 |
| `size` | `10` | 1 – 100 |
| `sortBy` | `id` | must be in the resource's whitelist |
| `direction` | `asc` | `asc` or `desc` |

Allowed `sortBy` values:

| Resource | Fields |
|---|---|
| Products | `id`, `name`, `price`, `stockQuantity` |
| Categories | `id`, `name` |
| Customers | `id`, `firstName`, `lastName`, `email` |
| Orders | `id`, `orderDate`, `totalAmount`, `status` |

Pagination is done **in the database** (`LIMIT/OFFSET` + a `COUNT` query) using `Pageable`,
`PageRequest`, `Sort` and `Page<T>` – records are never loaded and sliced in Java.

Examples:

```bash
curl "http://localhost:8080/api/products?page=0&size=10&sortBy=price&direction=asc"
curl "http://localhost:8080/api/products/search?name=belt&minPrice=30&maxPrice=50&sortBy=price&direction=desc"
curl "http://localhost:8080/api/products/search?categoryId=1&inStock=true"
curl "http://localhost:8080/api/orders?status=PENDING&sortBy=orderDate&direction=desc"
curl "http://localhost:8080/api/customers?page=1&size=5&sortBy=lastName"
```

Response shape:

```json
{
  "content": [ { "id": 2, "name": "Minimalist Card Holder", "price": 25.00, "...": "..." } ],
  "pageNumber": 0,
  "pageSize": 10,
  "totalElements": 7,
  "totalPages": 1,
  "last": true
}
```

Invalid values (`size=500`, `direction=up`, `sortBy=password`) return HTTP 400.

## 13. Orders, stock and transactions

### Atomic order creation (`OrderService.createOrder`, `@Transactional`)

1. Check the customer exists (404 otherwise)
2. Merge duplicate product lines, then load all products **with a row lock** (`SELECT … FOR UPDATE`)
3. Check every product has enough stock – all shortages reported together (409)
4. Calculate the total with `BigDecimal` (`unitPrice × quantity`, scale 2)
5. Create the `Order` and its `OrderItem`s
6. Deduct stock
7. Save the order (items are saved by cascade)

If anything throws, Spring rolls back the whole transaction – including stock already deducted.
This is proven by `OrderFlowIntegrationTest.createOrder_failureAfterStockDeduction_rollsBackEverything`.

### Preventing overselling

- `ProductRepository.findAllByIdForUpdate` uses `@Lock(PESSIMISTIC_WRITE)`. A second order for the same
  product waits until the first transaction commits, then sees the updated stock.
- Rows are always locked in id order, so two orders can't deadlock each other.
- `Product.version` (`@Version`) adds optimistic locking for every other product update; a lost
  update returns HTTP 409 "modified by another request".
- Proven by `OrderFlowIntegrationTest.concurrentOrders_neverOversell`: 10 orders fire at the same
  moment for a product with stock 5; never more than 5 units are sold and the final stock always equals
  5 minus the units sold.

### Status rules and restocking

```text
PENDING ──► CONFIRMED ──► SHIPPED ──► DELIVERED
   │            │
   └────────────┴──► CANCELLED
```

| Action | Allowed when | Stock effect |
|---|---|---|
| Cancel (`PUT …/status` `CANCELLED`) | PENDING or CONFIRMED | Restored once |
| Cancel again | never – CANCELLED is final (409) | none |
| Delete order | PENDING / CONFIRMED | Restored, then deleted |
| Delete order | CANCELLED | Deleted, **not** restored again |
| Delete order | SHIPPED / DELIVERED | Refused (409) |

Because CANCELLED is a final state and deletion of a cancelled order does not restock, the same stock
can never be returned twice.

This also holds under concurrency: `updateStatus` and `deleteOrder` load the order with
`OrderRepository.findByIdForUpdate` (`@Lock(PESSIMISTIC_WRITE)`). If two "cancel" requests arrive at the
same moment, the second waits for the first to commit, then sees `CANCELLED` and is rejected with 409.
The test `concurrentCancels_restoreStockOnlyOnce` fires 8 simultaneous cancellations and checks that
exactly one succeeds and the stock is restored only once.

## 14. Error format

All errors are produced by `GlobalExceptionHandler` (`@RestControllerAdvice`):

| Situation | Status |
|---|---|
| Bean validation failed (`@Valid` body or query params) | 400 |
| Malformed JSON / wrong data type / unknown enum value | 400 |
| Missing request parameter or file part | 400 |
| Unsupported sort field, bad price range, bad file type | 400 |
| Resource or endpoint not found | 404 |
| Wrong HTTP method | 405 |
| Business rule broken (insufficient stock, duplicate email, illegal status change, resource in use) | 409 |
| Concurrent modification / unique constraint race | 409 |
| Uploaded file too large | 413 |
| Wrong Content-Type | 415 |
| Unexpected server error (details are logged, not returned) | 500 |

## 15. Running the tests

```bash
mvn test
```

Tests use an **isolated in-memory H2 database in PostgreSQL mode** (`src/test/resources/application-test.properties`),
so they don't need PostgreSQL running and never touch your real data. Uploaded test files go to
`target/test-uploads`.

| Test class | Type | Covers |
|---|---|---|
| `service/ProductServiceTest` | Unit (Mockito) | create, reject unknown category, find by id, update, delete, delete-in-use, search, sort whitelist, stock adjustment |
| `service/OrderServiceTest` | Unit (Mockito) | valid order + total + stock deduction, insufficient stock, unknown customer/product, cancel restores stock, double cancel, illegal transitions |
| `service/FileStorageServiceTest` | Unit | saves to disk with UUID, auto-creates folder, rejects bad types / fake images / empty files / path traversal |
| `controller/ProductControllerTest` | Web layer (`@WebMvcTest`) | 201/200/204/400/404/409 codes, validation errors, malformed JSON, pagination params, multipart upload |
| `repository/RepositoryQueryTest` | `@DataJpaTest` | all derived queries, all `@Query` methods, locking query, pagination + sorting metadata, `@ManyToMany` join table + favourites queries |
| `integration/FavoritesIntegrationTest` | `@SpringBootTest` | add/list/remove favourites, idempotency, 404s, popular products, join-table cleanup on delete, HTML upload page |
| `integration/OrderFlowIntegrationTest` | `@SpringBootTest` | full order flow, insufficient stock, **transaction rollback**, cancel/delete restock rules, **concurrent orders**, **concurrent cancellations** |
| `integration/ProductApiIntegrationTest` | `@SpringBootTest` | product CRUD, search, pagination, **real image upload + download**, invalid files, categories, customers, unique email, 404/405, Swagger docs |

## 16. Configuration

`src/main/resources/application.properties` reads everything from environment variables, with safe defaults:

| Variable | Default | Meaning |
|---|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/inventory_db` | JDBC URL |
| `DB_USERNAME` | `postgres` | DB user |
| `DB_PASSWORD` | *(empty)* | DB password |
| `UPLOAD_DIR` | `uploads` | Image folder |
| `DB_INIT_MODE` | `always` | `never` to skip `schema.sql`/`data.sql` |
| `SERVER_PORT` | `8080` | HTTP port |

How values are loaded (highest priority first):

1. Real environment variables, e.g. `DB_PASSWORD=secret mvn spring-boot:run`
2. The optional `.env` file in the project folder (imported with
   `spring.config.import=optional:file:.env[.properties]`)
3. Defaults written in `application.properties`

`.env`, `uploads/` and `target/` are in `.gitignore`, so no password or uploaded file is committed.
Only `.env.example` (with placeholder values) is in the repository.

## 17. University Requirements Compliance Checklist

| # | Requirement | Implementation |
|---|---|---|
| 1 | Java 21, Spring Boot 3.x, Maven | `pom.xml` (`java.version=21`, parent `spring-boot-starter-parent 3.3.5`) |
| 2 | Spring Web, Data JPA, PostgreSQL, Hibernate, Validation, Swagger, Test | `pom.xml` dependencies |
| 3 | Layered packages | `controller/`, `service/`, `repository/`, `entity/`, `dto/request`, `dto/response`, `exception/`, `config/`, `util/` |
| 4 | `@RestController` | `ProductController`, `CategoryController`, `CustomerController`, `OrderController` |
| 5 | `@Service` | `ProductService`, `CategoryService`, `CustomerService`, `OrderService`, `FileStorageService` |
| 6 | Repositories extend `JpaRepository` + `@Repository` | all 5 interfaces in `repository/` |
| 7 | `@Configuration` | `config/OpenApiConfig`, `config/AppConfig` |
| 8 | Constructor injection only, no field `@Autowired` | every controller/service constructor (`grep -r "@Autowired" src/main` → nothing) |
| 9 | Controllers don't use repositories; logic in services | controllers only call services |
| 10 | DTOs instead of entities | `dto/request/*`, `dto/response/*`, `from(...)` mappers |
| 11 | 5 entities | `Category`, `Product`, `Customer`, `Order`, `OrderItem` (+ enum `OrderStatus`) |
| 12 | `@OneToMany` / `@ManyToOne` (all 7 listed) | `Category.products`, `Product.category`, `Customer.orders`, `Order.customer`, `Order.items`, `OrderItem.order`, `OrderItem.product` |
| 13 | Order–Product many-to-many through OrderItem | `OrderItem` entity, `order_items` table |
| 13a | Real `@ManyToMany` | `Customer.favoriteProducts` (`@JoinTable customer_favorite_products`) ⟷ `Product.favoredBy` |
| 14 | Cascades, FKs, fetch strategies | `Order.items` cascade ALL + orphanRemoval; FKs in `schema.sql`; all `@ManyToOne(fetch = LAZY)` |
| 15 | No JSON recursion | entities never serialized; DTO mappers |
| 16 | ≥ 2 derived queries | `ProductRepository.findByCategoryId`, `findByFavoredById`, `findByNameContainingIgnoreCase`, `findByStockQuantityLessThanEqual`, `existsByCategoryId`; `CustomerRepository.existsByEmailIgnoreCase`, `findByLastNameContainingIgnoreCase`; `OrderRepository.findByStatus`, `findByCustomerId`; `OrderItemRepository.existsByProductId` … |
| 17 | ≥ 2 `@Query` (JPQL, named params) | `ProductRepository.search` (price range + optional category), `ProductRepository.findAllByIdForUpdate`, `ProductRepository.findMostFavorited`, `OrderRepository.findByIdForUpdate`, `OrderRepository.findOrdersWithTotalAtLeast`, `calculateTotalSpentByCustomer`, `countOrdersByCustomer` |
| 18 | Tests for queries | `RepositoryQueryTest` |
| 19 | All CRUD endpoints in the spec | section 9; the 4 controllers |
| 20 | `@GetMapping`, `@PostMapping`, `@PutMapping`, `@DeleteMapping` | all controllers |
| 21 | `@PathVariable`, `@RequestParam`, `@RequestBody`, `@ModelAttribute`, `@Valid` | e.g. `ProductController.updateProduct` (`@PathVariable` + `@Valid @RequestBody`), `searchProducts` (`@RequestParam` + `@Valid @ModelAttribute PageParams`), `uploadImage` (`@RequestParam MultipartFile`) |
| 22 | Status codes 200, 201, 204, 400, 404, 409 | controllers + `GlobalExceptionHandler` |
| 23 | Validation annotations | `@NotNull`, `@NotBlank`, `@Size`, `@Min`, `@Max`, `@DecimalMin`, `@Digits`, `@Email`, `@Positive`, `@NotEmpty`, `@Pattern` in `dto/request/*` |
| 24 | Name not blank, price > 0, stock ≥ 0 | `ProductRequest` |
| 25 | Valid + unique email | `CustomerRequest.email` (`@Email`), `CustomerService.createCustomer/updateCustomer` + DB unique constraint |
| 26 | Quantity ≥ 1, non-empty order, category name not blank | `OrderItemRequest.quantity`, `OrderRequest.items` (`@NotEmpty`), `CategoryRequest.name` |
| 27 | `@RestControllerAdvice` structured errors | `GlobalExceptionHandler`, `ErrorResponse` |
| 28 | MultipartFile upload via `@RequestParam`, multipart/form-data | `ProductController.uploadImage`; HTML form `static/upload.html` |
| 29 | JPG/JPEG/PNG only, reject others, max size | `FileStorageService.validateImage`, `application.properties` (5 MB) |
| 30 | UUID names, saved to `uploads/`, dir auto-created | `FileStorageService.storeProductImage`, constructor |
| 31 | Path stored in DB, returned in response | `ProductService.uploadImage`, `Product.imagePath`, `ImageUploadResponse` |
| 32 | Path traversal prevention | `FileStorageService.resolveSafely`, file-name checks |
| 33 | Retrieve images | `GET /api/products/{id}/image` → `ProductController.getImage` |
| 34 | `Pageable`, `PageRequest`, `Sort`, `Page<T>` | `util/PageableFactory.create`, repository methods returning `Page<T>` |
| 35 | Pagination metadata | `PageResponse` (`content`, `pageNumber`, `pageSize`, `totalElements`, `totalPages`, `last`) |
| 36 | Validate params + whitelist sort fields | `PageParams` (`@Min`, `@Max`, `@Pattern`), `SORTABLE_FIELDS` in each service |
| 37 | `@Transactional` on writes, `readOnly = true` on reads | every service method |
| 38 | Atomic order creation in 7 steps | `OrderService.createOrder` |
| 39 | Rollback on failure | `OrderFlowIntegrationTest.createOrder_failureAfterStockDeduction_rollsBackEverything` |
| 40 | Prevent overselling | `@Lock(PESSIMISTIC_WRITE)` on `findAllByIdForUpdate` + `@Version` on `Product`; `concurrentOrders_neverOversell` test |
| 41 | Cancellation / restock rules, no double restock | `OrderStatus.allowedNextStatuses`, `OrderService.updateStatus/deleteOrder` with `OrderRepository.findByIdForUpdate` row lock (section 13); `concurrentCancels_restoreStockOnlyOnce` test |
| 42 | Swagger UI at `/swagger-ui/index.html`, multipart testable | springdoc + `OpenApiConfig`; `consumes = multipart/form-data` on upload |
| 43 | Tests (all 15 listed areas) | section 15 |
| 44 | Isolated test DB | `application-test.properties` (H2, `create-drop`) |
| 45 | PostgreSQL + env-var config, `.env.example`, `.gitignore` | `application.properties`, `.env.example`, `.gitignore` |
| 46 | Safe initialization, no data loss | `schema.sql` (`IF NOT EXISTS`), `data.sql` (`WHERE NOT EXISTS`), `ddl-auto=validate` |
| 47 | Sample data | `data.sql` (4 categories, 7 products, 3 customers, 3 favourites) |
| 48 | No Lombok, BigDecimal for money | entities and DTOs |

## 18. Midterm Assignment Checklist

Maps every mandatory point of the course's midterm specification to the code.

| Midterm requirement | Where it is implemented |
|---|---|
| **1. Layered architecture** (controller, service, repository, entity) | packages `controller/`, `service/`, `repository/`, `entity/` (+ `dto/`, `exception/`, `config/`, `util/`) |
| **1. Stereotype annotations** | `@RestController` on the 4 controllers, `@Service` on the 5 services, `@Repository` on the 5 repositories, `@Configuration` on `OpenApiConfig` and `AppConfig`, `@RestControllerAdvice` on `GlobalExceptionHandler` |
| **1. Constructor injection, no field `@Autowired`** | every controller and service has `private final` fields set in its constructor; `grep -r "@Autowired" src/main` finds nothing |
| **2. ≥ 3 entities** | 5 entities: `Category`, `Product`, `Customer`, `Order`, `OrderItem` |
| **2. ≥ 2 relationship types** | `@OneToMany` / `@ManyToOne` (Category–Product, Customer–Order, Order–OrderItem, OrderItem–Product) **and** `@ManyToMany` (`Customer.favoriteProducts` ⟷ `Product.favoredBy`) |
| **2. Repositories extend Spring Data interface** | all 5 repositories extend `JpaRepository` |
| **2. ≥ 2 method-name queries** | e.g. `ProductRepository.findByCategoryId`, `findByNameContainingIgnoreCase`, `findByFavoredById`; `OrderRepository.findByCustomerIdAndStatus`; `CustomerRepository.existsByEmailIgnoreCaseAndIdNot` |
| **2. ≥ 2 custom `@Query`** | `ProductRepository.search`, `findMostFavorited`, `findAllByIdForUpdate`; `OrderRepository.findOrdersWithTotalAtLeast`, `calculateTotalSpentByCustomer`, `countOrdersByCustomer`, `findByIdForUpdate` |
| **2. `@Transactional` on modifying methods** | every create/update/delete method in `ProductService`, `CategoryService`, `CustomerService`, `OrderService`; reads use `readOnly = true` |
| **3. `@GetMapping`, `@PostMapping`, `@PutMapping`, `@DeleteMapping`** | all 4 controllers (e.g. `ProductController`) |
| **3. `@PathVariable`** | e.g. `ProductController.getProduct(@PathVariable Long id)` |
| **3. `@RequestParam`** (filter / search / file) | `ProductController.searchProducts` (`name`, `minPrice`, …), `uploadImage(@RequestParam("file") MultipartFile file)` |
| **3. `@RequestBody` / `@ModelAttribute`** | `@RequestBody` on every create/update; `@ModelAttribute PageParams` on every list endpoint |
| **4. JSR-303 validation + `@Valid`** | `@NotNull`, `@NotBlank`, `@Size`, `@Min`, `@Email`, … in `dto/request/*`; `@Valid` before every `@RequestBody` and `@ModelAttribute` |
| **4. File upload with `MultipartFile` and `enctype="multipart/form-data"`** | `POST /api/products/{id}/image` (`consumes = multipart/form-data`); HTML form `static/upload.html` |
| **4. File physically stored, path in database** | `FileStorageService.storeProductImage` writes to `uploads/products/<uuid>.<ext>`; `ProductService.uploadImage` saves the path in `products.image_path` |
| **4. Server-side pagination & sorting with `Pageable` and `Sort`** | `util/PageableFactory` builds `PageRequest.of(page, size, Sort)`; repositories return `Page<T>`; e.g. `GET /api/products?page=0&size=10&sortBy=price&direction=asc` |

