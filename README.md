# Mini-Temporal

A compact crash-safe workflow engine built with Java, PostgreSQL, gRPC, and Docker.

It demonstrates:

- Event-sourced workflow history and deterministic replay.
- gRPC worker registration, leases, polling, completion, and heartbeats.
- Crash recovery for expired worker/activity leases.
- Activity heartbeats renew in-flight leases; abandoned attempts consume the retry budget and eventually fail to the DLQ.
- Activity idempotency keys backed by PostgreSQL uniqueness.
- Retries with exponential backoff plus jitter and a DLQ after max attempts.
- Concurrent workers using transactional `FOR UPDATE SKIP LOCKED` claims.
- A live dashboard at `http://localhost:8080`.
- Load, failure, and DLQ scripts.
- Versioned database migrations, separate worker/operator credentials, optional TLS, and persistent PostgreSQL data.
- Bounded gRPC deadlines, database-aware readiness checks, and a non-destructive backup restore drill.

## Architecture

There are only three runtime pieces:

- `postgres`: durable state, history, leases, idempotency, metrics, and DLQ.
- `engine`: one Java process with a gRPC API, scheduler loop, and dashboard.
- `worker`: one or more Java worker processes that register, heartbeat, poll, execute, and complete activities.

No Kafka, Kubernetes, Redis, or extra microservices are used.

## Run

Copy `.env.example` to `.env` for local development, then:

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
.\scripts\test.ps1
```

Load test:

```powershell
.\scripts\load-test.ps1 -Workflows 100 -Activities 3
```

Crash recovery test:

```powershell
.\scripts\failure-test.ps1 -Workflows 40 -Activities 3
```

Restore drill (restores into a temporary database, verifies the required tables, then removes the temporary database):

```powershell
.\scripts\restore-drill.ps1 -Backup .\mini-temporal-YYYYMMDD-HHMMSS.dump
```

DLQ test:

```powershell
.\scripts\dlq-test.ps1 -Workflows 5 -Activities 2
```

Database reconnection test:

```powershell
.\scripts\database-recovery-test.ps1 -Workflows 5 -Activities 2
```

## Data Model

`workflow_events` is append-only and stores ordered events per workflow. The scheduler reconstructs state by replaying events in sequence. `activities` holds current execution state and lease metadata. `activity_side_effects.idempotency_key` is unique, so an activity side effect can only be recorded once even when a lease expires and another worker retries the same activity.

## Retry And Recovery

Workers lease activities for `ACTIVITY_LEASE_SECONDS`; their periodic heartbeat renews both the worker lease and the active activity lease. A worker crash or stalled process lets the activity lease expire. That timeout consumes one attempt and enters `RETRY_WAIT` with exponential backoff and jitter. When the configured attempt limit is exhausted, including through repeated worker crashes, the activity moves to `DLQ` and its workflow becomes `FAILED`. Attempt start, worker-reported failure, lease timeout, and terminal failure are recorded in workflow history in the same transaction as the corresponding state changes.

## Recovery And Failure Semantics

- **Database reconnect:** HikariCP maintains the pool. Runtime connection acquisition retries a bounded number of times with capped exponential delay and jitter. If PostgreSQL is unavailable during startup, migrations retry a bounded number of times and the process exits if they still fail; Compose's restart policy retries the process. During a runtime outage, the scheduler retries on its next tick and an RPC that exhausts its connection retries returns an error so its caller can retry. Configure `DATABASE_CONNECT_RETRIES` and `DATABASE_CONNECTION_TIMEOUT_MS`.
- **Terminal workflow failure:** when an activity reaches the DLQ, the engine writes the DLQ record, appends a `WorkflowFailed` event, and marks the workflow `FAILED` in the same database transaction. Failed workflows stop being scheduled and appear in the dashboard.
- **External effects:** set `EXTERNAL_API_URL` on the worker to POST each activity's JSON input to an HTTP endpoint. Every retry sends the same `Idempotency-Key` header. The remote service must persist that key atomically with its own side effect and return the prior result for repeats. If a worker crashes after the remote action but before reporting completion, the retry may call the endpoint again; the stable key lets a compliant endpoint deduplicate it.
- **Database transaction boundary:** activity completion, the unique `activity_side_effects` record, workflow history event, and workflow/activity state changes commit together in PostgreSQL. A database transaction cannot atomically include an unrelated HTTP service. The external endpoint's idempotency contract is therefore required; without it, true exactly-once external effects cannot be promised.

The worker's demo behavior remains local when `EXTERNAL_API_URL` is unset. The optional endpoint should accept JSON POST requests and implement durable idempotency for the `Idempotency-Key` header.

## Security And Deployment

- Worker RPCs require `ENGINE_WORKER_TOKEN`; workflow creation, stats RPCs, and the dashboard API require `ENGINE_OPERATOR_TOKEN`. Production startup requires distinct tokens of at least 32 characters. Development defaults are for local use only.
- The AWS target architecture is documented in [`infra/aws/README.md`](infra/aws/README.md): ECS Fargate, RDS PostgreSQL Multi-AZ, Cognito MFA for dashboard operators, Secrets Manager, and CloudWatch. The dashboard is authenticated at the ALB, which injects the Cognito identity header; the engine trusts it only when its HTTP port is reachable from that ALB security group.
- `Db` runs migrations with `DATABASE_ADMIN_USER`/`DATABASE_ADMIN_PASSWORD`, provisions the separately configured `DATABASE_USER`/`DATABASE_PASSWORD` role, then uses only the application role for normal requests. The AWS task starts a one-shot `migrate` container and starts the engine only after it succeeds; the engine container receives no database-admin credentials. In local Compose, migrations run in the engine process and admin/application credentials intentionally fall back to the same development account.
- Production startup requires `APP_ENV=production`, `DATABASE_URL` with `sslmode=verify-full`, the AWS RDS CA bundle, and a trusted TLS endpoint. In the proposed AWS topology, the ALB terminates TLS and forwards gRPC over HTTP/2 within private subnets. The worker gRPC endpoint and dashboard must remain private to the approved network paths.
- Use Secrets Manager for production credentials and certificates; `.env` is for local development only. Compose publishes local ports only on `127.0.0.1`.
- PostgreSQL data lives in the named `temporal-data` volume. `scripts/backup.ps1` creates a custom-format dump; practice restoring it with `pg_restore` before relying on it.
- `EngineApp` applies SQL files under `src/main/resources/db/migration` before serving requests. Add a new numbered migration for each schema change. `schema.sql` is the readable baseline schema.
- Containers run as a non-root Java user. Pin image tags or digests to the versions approved by your deployment process.
- Compose publishes local development ports only on `127.0.0.1`; deploy behind network policy and a managed ingress in production. `/healthz` reports process liveness; `/readyz` also checks the database.

GitHub Actions runs Maven verification against PostgreSQL, including the database-backed service tests. The local test script briefly stops the engine and workers so runtime schedulers cannot race the isolated integration tests, then brings the runtime back even if Maven reports a failure.

## Production Readiness Boundary

This repository now includes an AWS deployment baseline, but it is not certified production software and the AWS stack has not been deployed or load-tested. Complete these release gates before production traffic:

- Set the production domain and ACM certificate, provision the stack only after reviewing the AWS estimate, and deploy through the protected workflow using an immutable commit-SHA image tag.
- Add database secret rotation, application token rotation without downtime, operator authorization groups/audit trail, rate limits, WAF policy, and an automated Java dependency vulnerability gate; the release workflow now gates container releases on ECR scan results.
- Configure and validate restore-point objectives and recovery-time objectives, confirm the SNS alarm subscription and end-to-end notification delivery, assign escalation ownership, and schedule multi-AZ failover/restore drills.
- Add durable workflow idempotency at the API boundary, bounded admission control, production load/soak and contention tests, and documented SLOs. The current dashboard is a compact status view rather than a full telemetry platform.
- Review the IAM task role, security group egress, database grants, Cognito user onboarding, and ECS/ALB health behavior against your organization’s security requirements.
- Define and test the external service's durable idempotency contract. PostgreSQL can deduplicate its own state changes, but cannot guarantee exactly-once effects in an unrelated system.
- Run soak, contention, failover, restore, and security testing at the intended workload and deployment topology. The local test script includes worker-reported DLQ, duplicate completion, and expired-lease retry cases, but these do not establish an SLO or production capacity guarantee.

The checks below were rerun against the rebuilt Java container on Docker Desktop on 2026-12-04. They verify local behavior, not production SLOs or AWS failover/authentication.

## Measured Metrics

Measured in Docker Desktop on this machine on 2026-12-04. Load latency percentiles are for the exact workflow batch. Rerun on the intended production-sized environment before using these numbers for capacity planning.

| Test | Command | Actual result |
| --- | --- | --- |
| Build and tests | `.\scripts\test.ps1` | Maven `verify` succeeded; 12 tests, 0 failures, 0 errors, 0 skipped. Includes PostgreSQL integration tests. |
| Load | `.\scripts\load-test.ps1 -Workflows 100 -Activities 3` | 100 workflows, 300 activities, elapsed 3405 ms, throughput 29.369 workflows/s and 88.106 activities/s, p50 2263.542 ms, p95 2645.436 ms, p99 2651.226 ms, 0 duplicate completions, 0 DLQ. |
| Duplicate delivery | `.\scripts\duplicate-test.ps1` | First completion accepted and non-duplicate; repeated completion accepted and marked duplicate; global counter increased from 1 to 2. |
| Retry and DLQ | `.\scripts\dlq-test.ps1 -Workflows 5 -Activities 2` | The five new workflows FAILED and five activities reached DLQ at attempt 5. Measured retry intervals: attempt 2 0.332–0.414s; attempt 3 0.583–0.788s; attempt 4 1.111–1.541s; attempt 5 2.278–2.962s. |
| Worker crash recovery | `.\scripts\failure-test.ps1 -Workflows 40 -Activities 3` | All 40 workflows / 120 activities completed after stopping and restarting workers; observed recovery 3335 ms. Duplicate counter remained at 1 during this run; no new duplicate completion was observed. |
| Database interruption | `.\scripts\database-recovery-test.ps1 -Workflows 5 -Activities 2 -DatabaseDownSeconds 5` | PostgreSQL was stopped for 5 seconds; the same five workflows / 10 activities completed after restart. Duplicate counter remained at 2. |
| Database role separation | Temporary migration and engine containers with separate admin/app credentials | Migration completed; app-role engine passed `/readyz`; app role could read workflows and perform a transactional insert that was rolled back. |
| AWS infrastructure | `npm ci`, `npm run typecheck`, and `npm run synth` with placeholder inputs | Dependency install, TypeScript check, and CDK synthesis succeeded; local Node 24 printed an engine-version warning because this project and CI target Node 22. No AWS resources were deployed. |
| Backup restore drill | `.\scripts\backup.ps1` then `.\scripts\restore-drill.ps1 -Backup <dump>` | Fresh dump restored into a temporary database; required tables were verified; temporary database and dump were removed. |

The external HTTP endpoint was covered only by a local fake endpoint test; its real-world durability, idempotency, and failure semantics remain unverified.
