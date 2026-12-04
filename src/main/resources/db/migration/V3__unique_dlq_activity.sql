-- A timed-out lease and a late worker response must never create multiple DLQ rows.
CREATE UNIQUE INDEX IF NOT EXISTS dlq_activity_id_uq ON dlq(activity_id);
