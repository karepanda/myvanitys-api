# MEMORY.md — MyVanitys API

Durable project memory shared by coding agents. Keep this file concise and remove stale information.

## Current state
- Spring Boot 4.1.1 API running on Java 25 with PostgreSQL and Flyway-managed schema changes.
- The `auth` context implements Google OAuth and JWT authentication; `product` implements catalog, vanity, and review behavior.
- Hexagonal boundaries are enforced by `ArchitectureTest`.
- Unit, integration, JaCoCo, and PIT mutation checks are configured through Maven.

## Decisions and rationale
- Keep domain and application behavior isolated from framework and persistence concerns.
- Treat `myvanitys-api-spec` as the source of truth for generated REST interfaces and models.
- Use Flyway migrations with Hibernate validation so schema evolution is explicit and repeatable.
- Separate database roles: Flyway runs as `myvanitys_migration` (DDL, `FLYWAY_USER`/`FLYWAY_PASSWORD`) and the app runs as `myvanitys_app` (DML only, `APP_DB_USER`/`APP_DB_PASSWORD`); provision via `src/main/resources/db/roles/01-separate-roles.sql` (which also revokes `CREATE` on `public` from `PUBLIC` and the runtime role).
- Security scanning gates same-repo PRs and a weekly schedule via `.github/workflows/security-scan.yml` (Gitleaks for secrets, Trivy for dependency and image findings). Private exceptions use the `SECURITY_GITLEAKS_ALLOWLIST`, `SECURITY_GITLEAKS_IGNORE`, and `SECURITY_TRIVY_IGNORE` repository secrets; fork commits require security review before promotion to a same-repo branch. See `doc/operations/SEC-09-security-scanning.md`.
- Preserve the established naming differences between `auth` and `product` until a dedicated refactor is approved.
- SEC-16: Product and review reads are paginated in the database (Spring Data `Pageable`, default size 20, max 100, stable ordering). Product responses no longer embed `reviews[]`; reviews are served by `GET /products/{productId}/reviews` ordered by `createdAt` desc then `reviewId` asc. Average rating for paged product reads is computed by a SQL aggregate (`AVG` over active reviews) rather than loading full review lists.
- SEC-17: JSON request bodies are capped at 64 KiB by `JsonBodySizeLimitFilter` (rejects `Content-Length` over the limit immediately; buffers streamed/chunked bodies up to the limit and rejects oversized ones with 413 before the controller runs). Field limits (comment ≤ 500, rating 1–5, `colorHex` pattern, trimmed search 2–100) are enforced by the generated OpenAPI constraints (`@Valid`/`@Pattern`/`@Size`/`@Min`/`@Max`) now that the validation provider is on the classpath. Search `LIKE` queries escape `%`, `_`, and `\` literally via `ESCAPE '\'`.
- SEC-18: Authenticated ordinary API requests use bounded, replica-local Bucket4j counters (120 reads and 30 writes per user per minute) stored in a Caffeine cache capped at 10,000 users with two-minute idle expiry. Refill is interval-based for deterministic per-interval enforcement; the documented boundary burst and per-replica scaling effects are accepted for the initial single-replica release. CORS runs before rate limiting and exposes `Retry-After` on 429 responses.
- SEC-21: Flyway V12 adds hashed/encrypted OAuth transaction storage, refresh-token families with token replay records, and shared auth rate-limit counters. Scheduled cleanup runs each delete batch in its own REQUIRES_NEW transaction, bounded by cleanup-batch-size and cleanup-max-batches; tokens of terminal families are drained before the empty families, and tokens of active families are retained. A partial unique index allows one unconsumed token per family, so rotation must consume the old token before inserting the new one, in the same transaction.

## Lessons and pitfalls
- Database and integration checks require PostgreSQL fixtures or Docker; plain unit tests must not start Spring.
- JWT tests intentionally exercise real jjwt/Jackson serialization instead of mocking it.
- The API specification dependency may require authenticated GitHub Packages access during builds.

## Next steps
- Re-run the SEC-34 restore drill against production with the separated database roles in place, using a retained backup, before the production cutover.

Update this file only when durable project state, decisions, lessons, or next steps change. Move permanent rules to `AGENTS.md`. Never add secrets, tokens, personal data, commit history, or routine task logs.
