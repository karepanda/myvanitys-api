# SEC-24 refresh rotation and logout

The existing 3.0.0-SNAPSHOT authentication contract is unchanged. Signing configuration (SEC-02) is unchanged.

## Coordinated activation proposal

Refresh support is disabled by default (`auth.refresh.enabled=false`). While disabled, login keeps its existing behavior, refresh/logout return 404, and access-token lifetime remains unchanged. No production YAML changes are included.

During SEC-26, after the SEC-25 web client is ready, activate with `AUTH_REFRESH_ENABLED=true` and an explicit `JWT_EXPIRATION=300` (or a shorter positive lifetime). Startup fails if refresh is enabled with a lifetime outside 1–300 seconds. Configure `auth.refresh.allowed-origins` with exact browser origins if the default production origins are insufficient. Local browser testing requires explicitly adding its origin; HTTPS is required for the Secure cookie.

Coordinate replica rollout: do not route enabled clients to disabled replicas. Previously issued access tokens retain their original expiry, including tokens issued before cutover. Drain the previous maximum lifetime before asserting that every outstanding JWT expires within five minutes. Rollback must coordinate client behavior and server configuration together.

## Session behavior

Login issues `__Host-myvanitys_refresh` with Secure, HttpOnly, SameSite=Strict, Path=/, and no Domain. Refresh credentials never appear in JSON. Exact Origin and `X-Requested-With: XMLHttpRequest` checks precede cookie reads. Duplicate header values are rejected. Refresh and logout have separate shared database rate-limit scopes, each defaulting to 60 requests per minute per client IP.

Refresh values contain 256 random bits. Only SHA-256 hashes are stored. Families have an absolute lifetime of 30 days by default (`auth.refresh.lifetime`); rotation does not extend it. Rotation and logout lock the same family row. Consumption and replacement insertion share one transaction. User lookup and JWT generation must succeed before that transaction commits. Preparation failures roll back token consumption and replacement insertion, so the same refresh token can be retried. Replay and expiry revocations commit without invoking session preparation. The store owns an independent commit boundary; successful rotation metrics are emitted only after that commit. Replay commits family revocation before returning 401. There is no grace window: concurrent refreshes can revoke a family, and clients must serialize refresh calls.

Logout accepts retained old tokens, revokes their family, and clears the browser cookie. Missing, invalid, expired, and revoked credentials receive an idempotent 204 once browser checks pass. An already issued access JWT remains valid until its original expiry.

## Interruption metrics

`auth.refresh.attempts` counts committed rotation outcomes with bounded `outcome` labels (`rotated`, `invalid`, `revoked_or_expired`, `replay`, `expired`). `auth.refresh.interruptions{reason="replay"}` counts family revocations from token reuse. The transport interruption metric is intentionally omitted: MVC wraps response-write I/O failures as `HttpMessageNotWritableException`, and exception advice can handle them before they escape the servlet filter. `RefreshResponseWriteIT` reproduces this behavior. No token, family, user, or origin values are metric labels.

A lost successful refresh response can leave the client holding a consumed token. Its retry revokes the family and requires login. Replay metrics cannot distinguish that interruption from an attack or concurrent refresh. A disconnect not observed by the server cannot be counted directly. Use replay metrics during cutover before considering any future grace policy. Response delivery failures after a committed rotation cannot roll back that rotation, and this implementation does not claim to measure them.

## Verification

Focused tests cover activation validation, cookie attributes, login issuance, Origin/header rejection, rate limiting, persisted hashes, replacement, replay revocation, expiry, logout, retained access JWT expiry, concurrent refreshes, and rotation racing logout. Real PostgreSQL and HTTP behavior are covered by `RefreshSessionIT`.
