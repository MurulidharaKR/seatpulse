# SeatPulse — High-Concurrency Event Ticketing & Seat-Locking Engine

SeatPulse is a production-grade backend ticketing engine built with **Java 21**, **Spring Boot 4.2**, and **PostgreSQL 17**. It solves the classic distributed ticketing race condition—preventing double-bookings, database deadlocks, and duplicate payment charges when thousands of users attempt to reserve the same seats simultaneously.

---

## Architecture & Engineering Highlights

* **Zero Double-Bookings via Pessimistic Row Locking**
  * Acquires PostgreSQL row-level exclusive locks (`SELECT ... FOR UPDATE` via `LockModeType.PESSIMISTIC_WRITE`) on targeted `show_seats` rows within a single ACID transaction, serializing concurrent seat reservations without overselling inventory.
* **Deadlock-Free Multi-Seat Reservations**
  * Sorts requested `showSeatIds` in deterministic ascending order before executing `FOR UPDATE`, eliminating circular `AB-BA` lock wait graphs (`40P01`) when two users select overlapping seats in reverse order simultaneously.
* **7-Minute Hold Lifecycle & Anti-Scalping Protection**
  * Transitions seats from `AVAILABLE` → `LOCKED` for `420 seconds` (7 minutes) upon reservation.
  * Reclaims expired holds both **inline** during read/lock operations and **asynchronously** via a 15-second background scheduler.
  * Tracks abandoned holds per user and enforces an automated anti-scalping cooldown after 3 or more expired reservations.
* **Idempotent, HMAC-Verified Payment Webhooks**
  * Validates incoming gateway webhooks using constant-time **HMAC-SHA256** (`X-Webhook-Signature`) verification over the raw HTTP request payload.
  * Guarantees strict idempotency via unique `eventId` and `gatewayPaymentId` database constraints—duplicate gateway retries return `ALREADY_PROCESSED` (`200 OK`) without double-issuing tickets.
  * Detects late payments arriving after a hold has expired and flags them (`LATE_PAYMENT_FLAGGED_FOR_REFUND`) instead of assigning already-released seats.
* **Stateless JWT Security & Role-Based Access Control**
  * Implements stateless authentication using `jjwt` (`OncePerRequestFilter`) with `USER` and `ADMIN` role isolation and integrated OpenAPI 3 / Swagger UI Bearer authentication.

---

## Tech Stack

| Layer | Technology |
| :--- | :--- |
| **Language & Runtime** | Java 21 |
| **Framework & Security** | Spring Boot 4.2, Spring Security, Spring Data JPA (Hibernate 7) |
| **Database & Migrations** | PostgreSQL 17, Flyway |
| **Serialization & Validation** | Jackson 3 (`tools.jackson`), Jakarta Bean Validation |
| **API Documentation** | SpringDoc OpenAPI / Swagger UI |
| **Integration Testing** | JUnit 5, AssertJ, Testcontainers (PostgreSQL 17) |

---

## Booking & Seat State Machine

```text
  [AVAILABLE] ──(POST /bookings/lock + FOR UPDATE)──► [LOCKED (7 min TTL)]
       ▲                                                    │         │
       │                                     (TTL Expired)  │         │ (Valid HMAC Webhook)
       └──────────────(Scheduler / Inline Reclaim)──────────┘         ▼
                                                                  [BOOKED]
                                                               (TKT-XXXXXXXX)
```

---

## Project Structure

```text
seatpulse/
├── src/
│   ├── main/
│   │   ├── java/com/seatpulse/
│   │   │   ├── auth/          # Registration, login, JWT token generation
│   │   │   ├── booking/       # SeatLockService, hold expiration scheduler, booking queries
│   │   │   ├── common/        # Global exception handling, custom domain exceptions
│   │   │   ├── config/        # SecurityConfig, OpenApiConfig, Jackson/Scheduler setup
│   │   │   ├── payment/       # PaymentService, PaymentController, HMAC webhook verifier
│   │   │   ├── security/      # JwtAuthenticationFilter, UserPrincipal
│   │   │   ├── show/          # Show & ShowSeat inventory management
│   │   │   ├── user/          # User entity, roles, repository
│   │   │   └── venue/         # Venue & VenueSeat catalog management
│   │   └── resources/
│   │       ├── db/migration/  # Flyway versioned SQL migrations (V1__init.sql)
│   │       └── application.yml
│   └── test/
│       └── java/com/seatpulse/booking/
│           └── SeatLockConcurrencyIntegrationTest.java
├── Dockerfile
├── docker-compose.yml
├── pom.xml
└── README.md
```

---

## API Reference

> **Base URL:** `http://localhost:8080/api/v1`  
> **Authentication:** Include `Authorization: Bearer <accessToken>` on all protected endpoints.

### 1. Authentication

| Method | Endpoint | Auth | Description |
| :--- | :--- | :--- | :--- |
| **`POST`** | `/auth/register` | Public | Register a new `USER` account |
| **`POST`** | `/auth/login` | Public | Authenticate credentials and receive a JWT access token |

<details>
<summary><strong>View Sample Request & Response (<code>POST /auth/login</code>)</strong></summary>

**Request**
```json
{
  "email": "user@seatpulse.com",
  "password": "StrongPassword123!"
}
```

**Response (`200 OK`)**
```json
{
  "accessToken": "eyJhbGciOiJIUzI1NiJ9...",
  "tokenType": "Bearer",
  "role": "USER"
}
```
</details>

---

### 2. Catalog & Show Inventory

| Method | Endpoint | Auth | Description |
| :--- | :--- | :--- | :--- |
| **`POST`** | `/venues` | `ADMIN` | Create a venue and auto-generate its row/seat matrix |
| **`POST`** | `/shows` | `ADMIN` | Schedule a show and initialize `AVAILABLE` show seats |
| **`GET`** | `/shows/{showId}/seats` | Authenticated | Fetch real-time seat map, pricing, and lock status |

<details>
<summary><strong>View Sample Request & Response (<code>GET /shows/{showId}/seats</code>)</strong></summary>

**Response (`200 OK`)**
```json
[
  {
    "showSeatId": 1,
    "rowLabel": "A",
    "seatNumber": 1,
    "tier": "VIP",
    "price": 850.00,
    "status": "BOOKED",
    "lockedUntil": null
  },
  {
    "showSeatId": 3,
    "rowLabel": "A",
    "seatNumber": 3,
    "tier": "VIP",
    "price": 850.00,
    "status": "AVAILABLE",
    "lockedUntil": null
  }
]
```
</details>

---

### 3. High-Concurrency Seat Locking & Bookings

| Method | Endpoint | Auth | Description |
| :--- | :--- | :--- | :--- |
| **`POST`** | `/bookings/lock` | `USER` | Atomically lock 1+ seats for 7 minutes (`SELECT ... FOR UPDATE`) |
| **`GET`** | `/bookings/my` | `USER` | Retrieve user bookings, hold expiration, and ticket codes |

<details>
<summary><strong>View Sample Request & Response (<code>POST /bookings/lock</code>)</strong></summary>

**Request**
```json
{
  "showId": 1,
  "showSeatIds": [1, 2]
}
```

**Response (`201 Created`)**
```json
{
  "bookingRef": "BKG-5F57416F",
  "ticketCode": null,
  "status": "PENDING_PAYMENT",
  "showId": 1,
  "showTitle": "Interstellar IMAX Re-Release",
  "venueName": "PVR IMAX Forum",
  "startsAt": "2026-12-25T19:00:00Z",
  "totalAmount": 1700.00,
  "expiresAt": "2026-12-11T09:40:44.423199Z",
  "seats": [
    { "showSeatId": 1, "rowLabel": "A", "seatNumber": 1, "tier": "VIP", "price": 850.00 },
    { "showSeatId": 2, "rowLabel": "A", "seatNumber": 2, "tier": "VIP", "price": 850.00 }
  ]
}
```

**Conflict Response (`409 Conflict` — Seat Already Locked or Booked)**
```json
{
  "timestamp": "2026-12-11T09:33:45.102Z",
  "status": 409,
  "error": "Conflict",
  "message": "One or more selected seats are no longer available"
}
```
</details>

---

### 4. Idempotent Payments & HMAC Webhooks

| Method | Endpoint | Auth | Description |
| :--- | :--- | :--- | :--- |
| **`POST`** | `/payments/orders/{bookingRef}` | `USER` | Create a gateway payment order for an active seat hold |
| **`POST`** | `/payments/webhook` | `HMAC-SHA256` | Process signed capture events idempotently (`X-Webhook-Signature`) |
| **`POST`** | `/payments/webhook/sign-test` | Authenticated | Compute a valid HMAC-SHA256 signature for local testing |

<details>
<summary><strong>View Sample Request & Response (<code>POST /payments/webhook</code>)</strong></summary>

**Headers**
```http
Content-Type: application/json
X-Webhook-Signature: ff7271b9fc74c8c96327e0a3374c90911dec9de88a083558496e202fbd40ef59
```

**Request**
```json
{
  "eventId": "evt_2001",
  "gatewayOrderId": "ord_c30f8f105397419d",
  "gatewayPaymentId": "pay_8001",
  "amount": 1700.00,
  "status": "CAPTURED"
}
```

**Response (`200 OK` — First Delivery)**
```json
{
  "status": "CONFIRMED:TKT-8A41C92E"
}
```

**Response (`200 OK` — Duplicate Retry)**
```json
{
  "status": "ALREADY_PROCESSED"
}
```

**Unauthorized Response (`401 Unauthorized` — Invalid or Tampered Signature)**
```json
{
  "error": "Invalid X-Webhook-Signature"
}
```
</details>

---

## Concurrency & Integration Test Suite

`SeatLockConcurrencyIntegrationTest` spins up an isolated **PostgreSQL 17** Docker container via **Testcontainers**, applies all Flyway migrations, and uses a `CountDownLatch` starting gate to synchronize multi-threaded contention:

1. **30-Thread Single-Seat Race (`thirtyConcurrentUsersRacingForOneSeat_onlyOneSucceedsZeroDoubleBookings`)**
   * 30 distinct authenticated users invoke `SeatLockService.lockSeats()` on the exact same `showSeatId` at the exact same millisecond.
   * **Verified Result:** Exactly **1** booking succeeds (`PENDING_PAYMENT`), **29** fail cleanly with `ConflictException` (`HTTP 409`), and **0** double-bookings occur.
2. **Reverse-Order Overlapping Seat Lock (`oppositeOrderSeatSelection_completesWithoutDeadlock`)**
   * User A requests `[Seat 1, Seat 2]` while User B simultaneously requests `[Seat 2, Seat 1]`.
   * **Verified Result:** Deterministic ascending ID sorting prevents PostgreSQL deadlocks (`40P01`); **1** user locks both seats and **1** receives `ConflictException`.
3. **End-to-End Idempotent Payment Replay (`fullBookingToIdempotentWebhookFlow_confirmsTicketOnce`)**
   * Verifies atomic transition from `LOCKED` → `BOOKED` with ticket generation (`CONFIRMED:TKT-...`) on initial webhook delivery, and `ALREADY_PROCESSED` on duplicate replay.

---

## Getting Started

### Prerequisites
* **Java 21+**
* **Docker Desktop** (required for Docker Compose and Testcontainers integration tests)
* **PostgreSQL 17** (if running outside Docker)

### Option 1: Run with Docker Compose (Recommended)
```bash
docker compose up --build
```
Once started, open Swagger UI at **`http://localhost:8080/swagger-ui.html`**.

### Option 2: Run with Maven Wrapper
```bash
# Run the multi-threaded Testcontainers suite (requires Docker running)
.\mvnw.cmd test

# Start the Spring Boot application
.\mvnw.cmd spring-boot:run
```

---

## Environment Variables

| Variable | Description | Default / Example |
| :--- | :--- | :--- |
| `SPRING_DATASOURCE_URL` | PostgreSQL JDBC connection URL | `jdbc:postgresql://localhost:5432/seatpulse` |
| `SPRING_DATASOURCE_USERNAME` | PostgreSQL database user | `seatpulse` |
| `SPRING_DATASOURCE_PASSWORD` | PostgreSQL database password | `seatpulse_dev_password` |
| `APP_JWT_SECRET` | Base64/256-bit secret key for signing JWTs | `ReplaceWithYour256BitProductionJwtSecretKey...` |
| `APP_WEBHOOK_SECRET` | HMAC-SHA256 secret for verifying gateway webhooks | `whsec_seatpulse_dev_secret_key_2026` |

---

## End-to-End Verification Flow (Swagger UI)

1. **Authenticate:** Register or log in via `POST /api/v1/auth/login`, copy `accessToken`, and click **Authorize** in Swagger UI.
2. **Inspect Inventory:** Call `GET /api/v1/shows/1/seats` to find `AVAILABLE` `showSeatId` values.
3. **Lock Seats:** Call `POST /api/v1/bookings/lock` to reserve seats for 7 minutes and obtain a `bookingRef`.
4. **Create Order:** Call `POST /api/v1/payments/orders/{bookingRef}` to generate a `gatewayOrderId`.
5. **Sign & Deliver Webhook:** Generate an HMAC signature via `POST /api/v1/payments/webhook/sign-test`, then submit the payload and `X-Webhook-Signature` header to `POST /api/v1/payments/webhook` to receive `CONFIRMED:TKT-...`.
6. **Verify Idempotency:** Resend the exact same webhook request to confirm `ALREADY_PROCESSED` is returned safely.