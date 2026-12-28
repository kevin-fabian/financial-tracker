# Financial Tracker

A multi-currency personal finance application built with Spring Boot 4, supporting accounts, transactions, categories, statistics, budgets, recurring transactions, shopping lists, household collaboration, and cross-device synchronization.

## Overview

Financial Tracker is a REST API service for managing personal finances. It provides:

- **Accounts** — multi-currency financial accounts with balance tracking
- **Transactions** — income and expense recording with batch import and summary series
- **Categories** — transaction categorization with aggregated spending data
- **Statistics** — balance, income, expense, and growth metrics with daily breakdowns
- **Budgets** — spending budgets with aggregated consumption tracking
- **Recurring Transactions** — scheduled transaction templates with automatic generation
- **Shopping Lists** — collaborative shopping lists with item management and completion tracking
- **Households** — shared financial management with invitations, member management, and real-time WebSocket updates
- **Sync** — cross-device data synchronization with cursor-based change tracking

The service authenticates via OAuth2 JWT (DPoP) and integrates with an external identity service for user management and entitlement checks.

## Tech Stack

- **Java** 25
- **Spring Boot** 4.x
- **PostgreSQL** 17

## Prerequisites

- **Java** 25 (JDK)
- **Maven** 3.9+ (or use the included `./mvnw` wrapper)
- **Docker** and **Docker Compose** (for PostgreSQL and Adminer)
- An external **identity-service** instance for OAuth2 authentication (JWT issuer and JWKS endpoint)

## Getting Started

### 1. Start PostgreSQL and Adminer

```bash
cd docker-compose
docker compose up -d
```

This starts PostgreSQL 17 on port `5432` and Adminer on port `8880`.

### 2. Create Database Users and Schema

```bash
# Create users and database
docker exec -i $(docker ps --filter "ancestor=postgres" -q | head -1) psql -U postgres -d postgres < docker-compose/db/init/01-create-users.sql

# Create schema
docker exec -i $(docker ps --filter "ancestor=postgres" -q | head -1) bash < docker-compose/db/init/02-create-schema.sh
```

### 3. Configure Environment

Create a `.env.local` file in the project root (or use the existing one):

```bash
DB_USERNAME=financial_tracker_apps
DB_PASSWORD=financial_tracker_apps
```

### 4. Build and Run

```bash
# Apply Liquibase migrations
./mvnw liquibase:update -pl app

# Build the application
./mvnw clean package -pl app

# Run locally
./mvnw spring-boot:run -pl app
```

The application starts on port **8050** with the `local-pg` profile (PostgreSQL).

### 5. Access the Application

- **API**: http://localhost:8050
- **Swagger UI**: http://localhost:8050/swagger-ui.html
- **Adminer**: http://localhost:8880 (database administration)

## Configuration

### Spring Profiles

| Profile | Description | Database |
|---|---|---|
| `local-pg` (default) | Local development with PostgreSQL | PostgreSQL on `localhost:5432` |
| `local` | Local development with H2 file-based DB | H2 file at `./data/expense-tracker-db` |
| `nonprod` | Docker-based non-production deployment | PostgreSQL via Docker network |
| `prod` | Production deployment | PostgreSQL on `localhost:5432` |

### Environment Variables

| Variable | Required | Description |
|---|---|---|
| `DB_USERNAME` | Yes (Docker) | PostgreSQL application user |
| `DB_PASSWORD` | Yes (Docker) | PostgreSQL application password |
| `SPRING_PROFILES_ACTIVE` | Yes (Docker) | Active Spring profile |
| `SPRING_DATASOURCE_URL` | Yes (Docker) | JDBC connection URL |
| `SPRING_DATASOURCE_USERNAME` | Yes (Docker) | Database username |
| `SPRING_DATASOURCE_PASSWORD` | Yes (Docker) | Database password |
| `SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_JWK_SET_URI` | Yes (Docker) | JWKS endpoint for JWT validation |
| `SPRING_SECURITY_OAUTH2_CLIENT_PROVIDER_IDENTITY_TOKEN_URI` | Yes (Docker) | OAuth2 token endpoint |
| `APP_CLIENTS_IDENTITY_SERVICE_BASE_URL` | Yes (Docker) | Identity service base URL |
| `APP_CLIENTS_IDENTITY_SERVICE_CLIENT_ID` | Yes (Docker) | OAuth2 client ID |

### Key Application Settings

- **Server port**: 8050
- **API versioning**: `X-API-VERSION` header (default `v1`)
- **Virtual threads**: enabled
- **JPA batch size**: 50
- **Cache**: Caffeine with 5-minute TTL, 10,000 max entries (categories, accounts, transactions, icons, households)

## Commands

### Development

| Command | Description |
|---|---|
| `./mvnw spring-boot:run -pl app` | Run the application locally |
| `./mvnw clean package -pl app` | Build the application JAR |

### Build

| Command | Description |
|---|---|
| `./mvnw clean package -pl app` | Build and package the application |
| `docker build -t financial-tracker:0.0.1-SNAPSHOT -f app/Dockerfile .` | Build Docker image |

### Test

| Command | Description |
|---|---|
| `./mvnw test -pl app` | Run all tests |
| `./mvnw test -pl app -Dtest=ClassName` | Run a specific test class |
| `./mvnw test -pl app -Dtest=ClassName#methodName` | Run a specific test method |

### Database (Liquibase)

| Command | Description |
|---|---|
| `./mvnw liquibase:update -pl app` | Apply pending database changesets |
| `./mvnw liquibase:status -pl app` | Show changelog status |
| `./mvnw liquibase:changelogReport -pl app` | Show detailed changelog report |
| `./mvnw liquibase:rollback -Dliquibase.rollbackTag=1.0 -pl app` | Rollback to a specific tag |
| `./mvnw liquibase:clearCheckSums -pl app` | Clear checksums (fix mismatches) |
| `./mvnw liquibase:dropAll -pl app` | Drop all database objects (dev only) |

### Docker Deployment

| Command | Description |
|---|---|
| `export $(grep -v '^#' .env.local \| xargs)` | Load environment variables |
| `docker compose -f ./docker-compose/docker-compose.yaml up --force-recreate financial-tracker` | Deploy the application via Docker Compose |

### Deployment Script

The `deploy.sh` script automates building and deploying the application via Docker Compose.

**Usage:**

```bash
# Deploy with local environment (default)
./deploy.sh

# Deploy with production environment
./deploy.sh --env=prod

# Skip build and deploy with production environment
./deploy.sh --skip-build --env=prod

```

**Options:**

| Option | Description |
|---|---|
| `--skip-build` | Skip `mvn clean package` and reuse existing JAR |
| `--env <environment>` | Environment to use (`local`, `prod`). Default: `local` |
| `-h, --help` | Show help message |

**Environment Files:**

- `.env.local` — Local development environment variables
- `.env.prod` — Production environment variables

The script loads the appropriate environment file based on the `--env` argument and deploys using `docker-compose/docker-compose.yaml`.

## Project Structure

```
financial-tracker/
├── app/
│   ├── src/
│   │   ├── main/
│   │   │   ├── java/com/fabiankevin/app/
│   │   │   │   ├── accounts/          # Account feature (domain, persistence, web)
│   │   │   │   ├── categories/        # Category feature (domain, persistence, web)
│   │   │   │   ├── transactions/      # Transaction feature (web layer)
│   │   │   │   ├── shopping_lists/    # Shopping list feature (domain)
│   │   │   │   ├── sync_devices/      # Sync feature (domain, persistence, web)
│   │   │   │   ├── services/          # Shared domain services (budgets, stats, households, etc.)
│   │   │   │   ├── models/            # Shared domain models (Transaction, Amount, Page, etc.)
│   │   │   │   ├── persistence/       # Shared JPA repositories and entities
│   │   │   │   ├── web/               # Shared controllers (budgets, stats, households, etc.)
│   │   │   │   ├── config/            # Spring configuration (security, cache, OpenAPI, WebSocket)
│   │   │   │   ├── clients/           # External service clients (identity-service)
│   │   │   │   ├── events/            # Event publishers (WebSocket)
│   │   │   │   ├── schedulers/        # Scheduled tasks
│   │   │   │   └── exceptions/        # Domain exceptions
│   │   │   └── resources/
│   │   │       ├── application.yaml           # Base configuration
│   │   │       ├── application-local.yaml     # H2 profile
│   │   │       ├── application-local-pg.yaml  # PostgreSQL local profile
│   │   │       ├── application-nonprod.yaml   # Non-production profile
│   │   │       ├── application-prod.yaml      # Production profile
│   │   │       └── db/                        # Liquibase changelogs
│   │   └── test/                    # Test suite
│   ├── Dockerfile                   # Multi-stage Docker build
│   └── pom.xml                      # App module POM
├── docker-compose/
│   ├── docker-compose.yaml          # PostgreSQL + Adminer
│   ├── docker-compose-app.yaml      # Application deployment
│   └── db/init/                     # Database initialization scripts
├── pom.xml                          # Parent POM
└── .env.local                       # Environment variables (not committed)
```

## Testing

### Running Tests

```bash
# Run all tests
./mvnw test -pl app

# Run a specific test class
./mvnw test -pl app -Dtest=CategoryControllerSpringBootTest

# Run a specific test method
./mvnw test -pl app -Dtest=TransactionServiceTest#testCreateTransaction
````

## Build and Deployment

### Local Build & Docker Build 

```bash
./mvnw clean package -pl app
# Build the Docker image
docker build -t financial-tracker:0.0.1-SNAPSHOT -f app/Dockerfile .

# Deploy using Docker Compose
export $(grep -v '^#' .env.local | xargs)
docker compose -f ./docker-compose/docker-compose.yaml up --force-recreate financial-tracker
```

The Dockerfile uses a multi-stage build with `eclipse-temurin:25-jre` as the runtime base. The container runs as a non-root user (UID 10001) with a read-only filesystem and `no-new-privileges` security option.

### Deployment Requirements

- PostgreSQL 17 database with `financial_tracker_schema`
- External identity-service for OAuth2 authentication
- Docker network `savi-network` (external) for container communication

## Additional Notes

### Architecture

The project follows a **light hexagonal architecture** with feature-based modules:

- **Feature modules** (`accounts`, `categories`, `transactions`, `sync_devices`) contain their own `domain/`, `persistence/`, and `web/` layers
- **Shared modules** (`services`, `models`, `persistence`, `web`) contain cross-cutting concerns (budgets, stats, households, shopping lists)
- **Domain models** are immutable Java records with `@Builder(toBuilder = true)`
- **Repository pattern**: domain repository interfaces with `Default*Repository` adapters and `Jpa*Repository` Spring Data interfaces

### Security

- OAuth2 Resource Server with JWT validation (DPoP enabled)
- Role hierarchy: `ADMIN > USER`
- Authorities extracted from JWT `scope` and `roles` claims
- Public endpoints: `/actuator/health`, `/actuator/info`, `/actuator/prometheus`, `/swagger-ui/**`, `/v3/api-docs/**`

### Real-time Updates

WebSocket endpoints for household collaboration:

- `/topic/households/{id}` — household updates
- `/topic/households/{id}/transactions` — transaction changes
- `/topic/households/{id}/budgets` — budget changes
- `/topic/households/{id}/recurring-transactions` — recurring transaction changes
- `/topic/households/{id}/accounts` — account changes
- `/topic/households/{id}/categories` — category changes
- `/queue/household-invitations` — invitation notifications
- `/queue/shopping-lists` — shopping list notifications

### Database Migrations

Liquibase manages all schema changes. The initial schema is defined in `db.changelog.1.0.initial-schema.yml`. Always run `./mvnw liquibase:update -pl app` after pulling changes that include new migrations.

### Troubleshooting

**Liquibase checksum mismatch:**
```bash
./mvnw liquibase:clearCheckSums -pl app
./mvnw liquibase:update -pl app
```

**Database connection issues:**
```bash
# Verify PostgreSQL is running
docker ps | grep postgres

# Check logs
docker logs postgres

# Test connection
docker exec -i postgres psql -U postgres -d postgres -c "SELECT 1;"
```

**Schema not found:**
```bash
# Recreate users and schema
docker exec -i $(docker ps --filter "ancestor=postgres" -q | head -1) psql -U postgres -d postgres < docker-compose/db/init/01-create-users.sql
docker exec -i $(docker ps --filter "ancestor=postgres" -q | head -1) bash < docker-compose/db/init/02-create-schema.sh
```