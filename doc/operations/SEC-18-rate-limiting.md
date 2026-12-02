# SEC-18 Per-user API rate limiting

## Production policy

Ordinary authenticated API traffic is limited per user and per application replica:

| Request class | Methods | Capacity | Refill |
| --- | --- | ---: | --- |
| Read | `GET`, `HEAD` | 120 requests | Every minute |
| Write | All other authenticated methods | 30 requests | Every minute |

The read and write budgets are independent. CORS preflight, public authentication endpoints, and
health probes have no authenticated user identifier and therefore are not included in this
per-user policy.

Exhausted requests receive HTTP `429 Too Many Requests`, an `application/problem+json` body, and a
`Retry-After` header containing the whole number of seconds until the bucket refills.

Bucket4j uses interval refill: exhausted capacity returns at once after one minute. This makes the
threshold deterministic—the 121st read or 31st write before refill is rejected—but it is not a
strict sliding-window counter. Traffic around a refill boundary can consume one full bucket just
before the boundary and another full bucket just after it. This fixed-window burst tradeoff is
accepted for the initial single-replica release; move to a shared sliding-window or continuously
refilled policy if tighter burst control becomes a product requirement.

## Memory bounds and expiry

Bucket4j counters are stored in a local Caffeine cache. The cache starts with a maximum of 10,000
users per replica and removes entries after two minutes without access. These two constraints keep
the limiter bounded even if many distinct valid user identifiers reach the service.

The defaults can be changed with:

| Environment variable | Default |
| --- | ---: |
| `RATE_LIMIT_READS_PER_MINUTE` | `120` |
| `RATE_LIMIT_WRITES_PER_MINUTE` | `30` |
| `RATE_LIMIT_MAXIMUM_USERS` | `10000` |
| `RATE_LIMIT_IDLE_EXPIRATION` | `2m` |

## Replica scaling impact

Production starts with one replica (`railway.toml` sets `numReplicas = 1`), so the configured
limits are the effective limits seen by each user.

Counters are intentionally local to a replica. If production scales to `N` replicas and requests
for one user can reach every replica, that user can make up to `N × 120` reads and `N × 30` writes
per minute. Before increasing the replica count, either move Bucket4j state to a shared atomic
backend or divide each per-replica capacity by the intended replica count. Sticky routing alone
reduces this multiplication but does not preserve limits during failover or rebalancing.
