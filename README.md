# myvanitys-api

REST API for MyVanitys: product catalog, reviews, and Google OAuth + JWT authentication. Spring Boot 4.1.1, Java 25, hexagonal architecture.

- Architecture, boundaries, and diagrams: [doc/ARCHITECTURE.md](doc/ARCHITECTURE.md)
- Contributor/agent guide: [AGENTS.md](.agents/AGENTS.md)

## For API consumers

Building a client against this API (mobile, web, or any backend)? Start with [doc/API_OVERVIEW.md](doc/API_OVERVIEW.md) — authentication, core concepts, endpoints, and the error contract. The rest of this README is contributor setup.

---

## Prerequisites

- Java 25 via asdf: `asdf install` (pins `temurin-25.0.4+101.0.LTS` in `.tool-versions`)
- Docker (for local PostgreSQL and for integration tests)
- Access to GitHub Packages for `com.myvanitys:myvanitys-api-spec` (configure a `github` server in `~/.m2/settings.xml`)

## Local setup

1. Start PostgreSQL:
   ```bash
   docker compose up -d
   ```
   The `postgres` service exposes `localhost:5432` with database `myvanitysdb`, user `myvanitys`, password `secret`.

2. Export Google OAuth credentials (required by the `local` profile):
   ```bash
   export GOOGLE_CLIENT_ID=your-client-id
   export GOOGLE_CLIENT_SECRET=your-client-secret
   ```

3. Generate a JWT signing secret without displaying it, then run the app:
   ```bash
   export JWT_SECRET="$(openssl rand -base64 48)"
   mvn spring-boot:run -Dspring-boot.run.profiles=local
   ```
   Base URL `http://localhost:8080/myvanitys` (context path `/myvanitys`). Health: `http://localhost:8080/myvanitys/actuator/health`.

Flyway runs migrations on startup; Hibernate uses `ddl-auto: validate`.

## Authentication rate-limit configuration

Authentication limits are shared through PostgreSQL and use an HMAC of the client IP. Production
requires `AUTH_RATE_LIMIT_HMAC_SECRET` (at least 32 characters) and trusts `X-Real-IP` by default.
The trusted header can be changed or disabled with `AUTH_RATE_LIMIT_CLIENT_IP_HEADER`; forwarded
headers are otherwise not processed. Available variables:

- `AUTH_RATE_LIMIT_HMAC_SECRET` — required outside the fake local/test profiles.
- `AUTH_RATE_LIMIT_LOGIN_PER_MINUTE` — default `20`.
- `AUTH_RATE_LIMIT_REGISTER_PER_MINUTE` — default `10`.
- `AUTH_RATE_LIMIT_REFRESH_PER_MINUTE` — default `60`, reserved for the future refresh endpoint.
- `AUTH_RATE_LIMIT_CLIENT_IP_HEADER` — empty by default; `X-Real-IP` by default in production.

## Build and test

```bash
mvn clean compile                       # compile
mvn test                                # unit tests (no Docker)
mvn clean verify                        # unit + integration + JaCoCo gate (Docker required)
mvn package -DskipTests                 # build jar
mvn test-compile org.pitest:pitest-maven:mutationCoverage   # mutation testing
```

Full command reference: [AGENTS.md](.agents/AGENTS.md).

### JWT signing key

No Spring profile is active by default. Select `local` or `docker` explicitly and supply
`JWT_SECRET` to the application process. Generate a fresh value without displaying it:

```bash
export JWT_SECRET="$(openssl rand -base64 48)"
mvn spring-boot:run -Dspring-boot.run.profiles=local
```

For Docker, inject the same environment variable into the application container through your
secret manager or environment configuration. Never commit it or print it in logs or tickets.
The value is used as UTF-8 bytes, not decoded as Base64. Startup rejects missing, blank,
unresolved, shorter than 32-byte, and former repository development keys.
The test profile generates a random key per application context.
