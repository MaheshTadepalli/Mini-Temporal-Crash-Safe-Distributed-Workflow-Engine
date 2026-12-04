-- Support the scheduler's running-work scan and the dashboard's recent completion/failure views.
CREATE INDEX IF NOT EXISTS workflows_running_created_idx
  ON workflows(created_at) WHERE status='RUNNING';
CREATE INDEX IF NOT EXISTS workflows_completed_updated_idx
  ON workflows(updated_at DESC) WHERE status='COMPLETED';
CREATE INDEX IF NOT EXISTS dlq_created_idx ON dlq(created_at DESC);
CREATE INDEX IF NOT EXISTS activity_side_effects_created_idx ON activity_side_effects(created_at DESC);
