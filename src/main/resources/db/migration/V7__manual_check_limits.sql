CREATE TABLE commutewatch.manual_checks (
    owner_id uuid NOT NULL REFERENCES commutewatch.users ON DELETE CASCADE,
    commute_id uuid REFERENCES commutewatch.commutes ON DELETE CASCADE,
    next_check timestamptz NOT NULL,
    token uuid,
    expires_at timestamptz NOT NULL,
    UNIQUE NULLS NOT DISTINCT (owner_id, commute_id)
);
