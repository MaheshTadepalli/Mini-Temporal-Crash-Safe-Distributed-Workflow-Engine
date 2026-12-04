-- Durable schema: workflow_events is replay history; the other tables are indexes/current state for execution.
-- Each SQL state change and its corresponding event are committed together by the Java transaction.
CREATE TABLE IF NOT EXISTS workflows (
  workflow_id TEXT PRIMARY KEY,
  workflow_type TEXT NOT NULL,
  status TEXT NOT NULL CHECK (status IN ('RUNNING', 'COMPLETED', 'FAILED')),
  activity_count INT NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS workflow_events (
  workflow_id TEXT NOT NULL REFERENCES workflows(workflow_id) ON DELETE CASCADE,
  seq BIGINT NOT NULL,
  event_type TEXT NOT NULL,
  payload JSONB NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (workflow_id, seq)
);

CREATE INDEX IF NOT EXISTS workflow_events_created_idx ON workflow_events(created_at);
CREATE INDEX IF NOT EXISTS workflows_running_created_idx ON workflows(created_at) WHERE status='RUNNING';
CREATE INDEX IF NOT EXISTS workflows_completed_updated_idx ON workflows(updated_at DESC) WHERE status='COMPLETED';

CREATE TABLE IF NOT EXISTS workers (
  worker_id TEXT PRIMARY KEY,
  worker_name TEXT NOT NULL,
  status TEXT NOT NULL CHECK (status IN ('ONLINE', 'EXPIRED')),
  registered_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  last_heartbeat_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  lease_expires_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE IF NOT EXISTS activities (
  activity_id TEXT PRIMARY KEY,
  workflow_id TEXT NOT NULL REFERENCES workflows(workflow_id) ON DELETE CASCADE,
  activity_type TEXT NOT NULL,
  idempotency_key TEXT NOT NULL UNIQUE,
  input JSONB NOT NULL,
  result TEXT,
  status TEXT NOT NULL CHECK (status IN ('SCHEDULED', 'LEASED', 'COMPLETED', 'RETRY_WAIT', 'DLQ')),
  attempt INT NOT NULL DEFAULT 0,
  max_attempts INT NOT NULL,
  leased_by TEXT REFERENCES workers(worker_id),
  lease_expires_at TIMESTAMPTZ,
  next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  last_error TEXT,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS activities_ready_idx ON activities(status, next_attempt_at, lease_expires_at);
CREATE INDEX IF NOT EXISTS activities_workflow_idx ON activities(workflow_id);

CREATE TABLE IF NOT EXISTS activity_side_effects (
  idempotency_key TEXT PRIMARY KEY,
  activity_id TEXT NOT NULL,
  worker_id TEXT NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS activity_side_effects_created_idx ON activity_side_effects(created_at DESC);

CREATE TABLE IF NOT EXISTS activity_attempt_events (
  id BIGSERIAL PRIMARY KEY,
  activity_id TEXT NOT NULL,
  worker_id TEXT NOT NULL,
  attempt INT NOT NULL,
  leased_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS activity_attempt_events_activity_idx ON activity_attempt_events(activity_id, attempt);

CREATE TABLE IF NOT EXISTS duplicate_completions (
  id BIGSERIAL PRIMARY KEY,
  activity_id TEXT NOT NULL,
  idempotency_key TEXT NOT NULL,
  worker_id TEXT NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS dlq (
  dlq_id BIGSERIAL PRIMARY KEY,
  activity_id TEXT NOT NULL,
  workflow_id TEXT NOT NULL,
  idempotency_key TEXT NOT NULL,
  attempts INT NOT NULL,
  error TEXT NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS dlq_activity_id_uq ON dlq(activity_id);
CREATE INDEX IF NOT EXISTS dlq_created_idx ON dlq(created_at DESC);

CREATE TABLE IF NOT EXISTS metrics (
  metric_name TEXT PRIMARY KEY,
  metric_value BIGINT NOT NULL DEFAULT 0
);

INSERT INTO metrics(metric_name, metric_value)
VALUES
  ('started_workflows', 0),
  ('completed_workflows', 0),
  ('completed_activities', 0),
  ('failed_attempts', 0),
  ('duplicate_completions', 0)
ON CONFLICT (metric_name) DO NOTHING;
