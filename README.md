# Mini-Temporal

A compact crash-safe workflow engine built with Java, PostgreSQL, gRPC, and Docker.

It demonstrates:

- Event-sourced workflow history and deterministic replay.
- gRPC worker registration, leases, polling, completion, and heartbeats.
- Crash recovery for expired worker/activity leases.
- Activity idempotency keys backed by PostgreSQL uniqueness.
- Retries with exponential backoff plus jitter and a DLQ after max attempts.
- Concurrent workers using transactional `FOR UPDATE SKIP LOCKED` claims.
- A live dashboard at `http://localhost:8080`.
- Load, failure, and DLQ scripts.

## Architecture

There are only three runtime pieces:

- `postgres`: durable state, history, leases, idempotency, metrics, and DLQ.
- `engine`: one Java process with a gRPC API, scheduler loop, and dashboard.
- `worker`: one or more Java worker processes that register, heartbeat, poll, execute, and complete activities.

No Kafka, Kubernetes, Redis, or extra microservices are used.

## Run

```powershell
docker compose up -d --build postgres engine
docker compose up -d --scale worker=4 worker
```

Dashboard:

```text
http://localhost:8080
```

Start a load run:

```powershell
docker compose run --rm -e ENGINE_HOST=engine engine client load 100 3
```

Read live stats:

```powershell
docker compose run --rm -e ENGINE_HOST=engine engine client stats
```

## Tests

Unit tests:

```powershell
docker run --rm -v ${PWD}:/app -w /app maven:3.9.8-eclipse-temurin-21 mvn test
```

Load test:

```powershell
.\scripts\load-test.ps1 -Workflows 100 -Activities 3
```

Crash recovery test:

```powershell
.\scripts\failure-test.ps1 -Workflows 40 -Activities 3
```

DLQ test:

```powershell
.\scripts\dlq-test.ps1 -Workflows 5 -Activities 2
```

## Data Model

`workflow_events` is append-only and stores ordered events per workflow. The scheduler reconstructs state by replaying events in sequence. `activities` holds current execution state and lease metadata. `activity_side_effects.idempotency_key` is unique, so an activity side effect can only be recorded once even when a lease expires and another worker retries the same activity.

## Retry And Recovery

Workers lease activities for `ACTIVITY_LEASE_SECONDS`. If a worker dies, the scheduler moves expired `LEASED` activities back to `SCHEDULED`. Failures move to `RETRY_WAIT` with exponential backoff and jitter. After `MAX_ATTEMPTS`, the activity is moved to `DLQ` and a row is written to `dlq`.

## Measured Metrics

These were measured in Docker Desktop on this machine on 2026-08-21 using the scripts in this repository. Rerun the scripts on another machine before comparing performance numbers.

| Test | Command | Actual result |
| --- | --- | --- |
| Unit tests | `docker run --rm -v mini_temporal_m2:/root/.m2 -v ${PWD}:/app -w /app maven:3.9.8-eclipse-temurin-21 mvn test` | 4 tests, 0 failures |
| Load | `docker compose run --rm -e ENGINE_HOST=engine engine client load 100 3` | 100 workflows, 300 activities, elapsed 3581 ms, workflow throughput 27.925/sec, activity throughput 110.266/sec, p50 2156.918 ms, p95 2562.510 ms, p99 2574.900 ms, duplicates 0, DLQ 0 |
| Duplicate delivery | `.\scripts\duplicate-test.ps1` | First completion accepted and non-duplicate, second completion accepted as duplicate, duplicate count 1 |
| Retry and DLQ | `.\scripts\dlq-test.ps1 -Workflows 5 -Activities 2` | 5 activities reached DLQ after 5 attempts each, duplicate count 0. Observed retry gaps included 0.361-0.418s, 0.648-0.782s, 1.096-1.353s, and 2.068-2.792s, showing exponential backoff plus jitter. |
| Crash recovery | `.\scripts\failure-test.ps1 -Workflows 40 -Activities 3` | 40 workflows, 120 activities completed after worker stop/restart, observed recovery 5222 ms, p50 1935.711 ms, p95 4478.535 ms, p99 7232.061 ms, duplicate count 0, DLQ 0 |
