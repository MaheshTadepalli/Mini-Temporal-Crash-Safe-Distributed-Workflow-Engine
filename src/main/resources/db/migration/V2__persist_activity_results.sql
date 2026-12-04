-- Store a worker result in the activity row and ActivityCompleted event in the same commit.
ALTER TABLE activities ADD COLUMN IF NOT EXISTS result TEXT;
