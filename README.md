# Custom Spring Boot Starter for Multi-Tenant Data Source Routing

A reusable Spring Boot starter that provides **auto-configured, header-based multi-tenant data source routing**. A single application instance serves multiple tenants, each with a fully isolated database, selected automatically via the `X-Tenant-ID` HTTP header.

---

## Table of Contents
1. [Architecture Overview](#architecture-overview)
2. [Module Structure](#module-structure)
3. [Key Components](#key-components)
4. [Prerequisites](#prerequisites)
5. [Build the Starter Locally](#build-the-starter-locally)
6. [Run with Docker Compose](#run-with-docker-compose)
7. [API Reference](#api-reference)
8. [Configuration Reference](#configuration-reference)
9. [Health Check](#health-check)
10. [Running Tests](#running-tests)

---

## Architecture Overview

```
HTTP Request (X-Tenant-ID: tenant1)
        │
        ▼
TenantInterceptor          ← Reads header, validates tenant, sets ThreadLocal
        │
        ▼
TenantContext (ThreadLocal) ← Stores "tenant1" for the life of the request
        │
        ▼
TenantAwareRoutingDataSource ← AbstractRoutingDataSource reads ThreadLocal key
        │
        ├──▶ HikariCP Pool → tenant1_db
        ├──▶ HikariCP Pool → tenant2_db
        └──▶ HikariCP Pool → tenant3_db
```

---

## Module Structure

```
multitenancy-parent/
├── pom.xml                                 # Parent POM
├── docker-compose.yml                      # One-command startup
├── .env.example                            # Environment variable documentation
├── db-init/
│   └── init-tenant-dbs.sh                 # PostgreSQL DB initialization script
├── multitenancy-spring-boot-starter/       # REUSABLE STARTER
│   └── src/main/java/com/example/multitenancy/
│       ├── TenantContext.java
│       ├── TenantAwareRoutingDataSource.java
│       ├── TenantInterceptor.java
│       ├── exception/
│       │   ├── TenantException.java
│       │   ├── TenantHeaderMissingException.java
│       │   ├── TenantNotFoundException.java
│       │   └── TenantExceptionHandler.java
│       └── autoconfigure/
│           ├── MultiTenancyProperties.java
│           ├── MultiTenancyAutoConfiguration.java
│           └── TenantSchemaInitializer.java
└── demo-application/                       # DEMO APP
    ├── Dockerfile
    └── src/main/java/com/example/demo/
        ├── DemoApplication.java
        ├── entity/User.java
        ├── repository/UserRepository.java
        ├── controller/UserController.java
        └── health/TenantDataSourcesHealthIndicator.java
```

---

## Key Components

| Component | Purpose |
|-----------|---------|
| `TenantContext` | `ThreadLocal<String>` — stores the current tenant ID per request thread |
| `TenantAwareRoutingDataSource` | Extends `AbstractRoutingDataSource`, returns the current tenant ID as the lookup key |
| `TenantInterceptor` | `HandlerInterceptor` — reads `X-Tenant-ID` header, validates it, sets/clears `TenantContext` |
| `TenantExceptionHandler` | `@RestControllerAdvice` — converts `TenantHeaderMissingException` → 400, `TenantNotFoundException` → 404 |
| `MultiTenancyAutoConfiguration` | Spring Boot auto-configuration — wires all of the above from `application.yml` |
| `TenantSchemaInitializer` | Applies Hibernate DDL to **every** tenant DataSource on `ApplicationReadyEvent` |
| `TenantDataSourcesHealthIndicator` | Actuator health check at `/actuator/health/datasources` for all tenant pools |

---

## Prerequisites

- **Java 17+**
- **Maven 3.8+**
- **Docker & Docker Compose** (for the containerized run)

---

## Build the Starter Locally

```bash
# Clone / enter the project root
cd "Build a Custom Spring Boot Starter for Multi-Tenant Data Source Routing"

# Build everything and install the starter into your local Maven repo
mvn clean install

# Run tests only
mvn clean test
```

Expected output:
```
[INFO] BUILD SUCCESS
[INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0
```

---

## Run with Docker Compose

### 1. Copy the environment file
```bash
cp .env.example .env
# Edit .env if you want to change credentials
```

### 2. Start all services
```bash
docker-compose up --build
```

This will:
- Start a **PostgreSQL 14** container
- Run `db-init/init-tenant-dbs.sh` to create `tenant1_db`, `tenant2_db`, `tenant3_db`
- Build and start the **Spring Boot demo app**
- Expose the API on `http://localhost:8080`

### 3. Verify services are healthy
```bash
docker-compose ps
# Both 'app' and 'db' should show status 'healthy'
```

### 4. Confirm databases exist
```bash
docker exec -it postgres_db psql -U user -c "\l"
# Should list tenant1_db, tenant2_db, tenant3_db
```

---

## API Reference

### Create a user — `POST /api/users`

```bash
curl -X POST http://localhost:8080/api/users \
  -H "Content-Type: application/json" \
  -H "X-Tenant-ID: tenant1" \
  -d '{"name":"Alice","email":"alice@acme.com"}'
```

**Response 201 Created:**
```json
{ "id": 1, "name": "Alice", "email": "alice@acme.com" }
```

---

### List all users — `GET /api/users`

```bash
curl http://localhost:8080/api/users \
  -H "X-Tenant-ID: tenant1"
```

**Response 200 OK:** array of user objects for tenant1 only.

---

### Get user by ID — `GET /api/users/{id}`

```bash
# Returns 200 for tenant1's user
curl http://localhost:8080/api/users/1 -H "X-Tenant-ID: tenant1"

# Returns 404 — user belongs to tenant1, not tenant2
curl http://localhost:8080/api/users/1 -H "X-Tenant-ID: tenant2"
```

---

### Error cases

| Scenario | Status | Body |
|----------|--------|------|
| Missing `X-Tenant-ID` header | `400 Bad Request` | `{"error":"Bad Request","message":"X-Tenant-ID header is missing"}` |
| Unknown tenant ID | `404 Not Found` | `{"error":"Not Found","message":"Tenant not found: unknown"}` |

---

## Configuration Reference

`demo-application/src/main/resources/application.yml`:

```yaml
multitenancy:
  enabled: true          # Set to false to disable the starter
  tenants:
    - id: tenant1
      url: jdbc:postgresql://localhost:5432/tenant1_db
      username: user
      password: password
    - id: tenant2
      url: jdbc:postgresql://localhost:5432/tenant2_db
      username: user
      password: password
    - id: tenant3
      url: jdbc:postgresql://localhost:5432/tenant3_db
      username: user
      password: password

spring:
  jpa:
    hibernate:
      ddl-auto: update
```

> No code changes needed — update YAML and restart to reconfigure tenants.

---

## Health Check

The custom health indicator exposes the status of all tenant connection pools:

```bash
curl http://localhost:8080/actuator/health/datasources
```

**Response:**
```json
{
  "status": "UP",
  "components": {
    "tenant1": { "status": "UP", "details": { "database": "PostgreSQL", "validationQuery": "isValid()" } },
    "tenant2": { "status": "UP", "details": { "database": "PostgreSQL", "validationQuery": "isValid()" } },
    "tenant3": { "status": "UP", "details": { "database": "PostgreSQL", "validationQuery": "isValid()" } }
  }
}
```

---

## Running Tests

Integration tests cover:
- **Data isolation**: Users created in `tenant1` are NOT visible in `tenant2`
- **Cross-tenant 404**: Looking up `tenant1`'s user ID via `tenant2` returns 404
- **Missing header**: Returns 400
- **Invalid tenant**: Returns 404

```bash
mvn clean test -pl demo-application
```
