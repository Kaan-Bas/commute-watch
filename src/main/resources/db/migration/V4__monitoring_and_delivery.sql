CREATE INDEX commutes_monitoring_idx ON commutewatch.commutes(id) WHERE active AND schedule_enabled;

CREATE TABLE commutewatch.monitor_lease (
    singleton boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    token uuid,
    locked_until timestamptz NOT NULL DEFAULT '-infinity',
    next_run timestamptz NOT NULL DEFAULT '-infinity',
    cursor_id uuid NOT NULL DEFAULT '00000000-0000-0000-0000-000000000000'
);
INSERT INTO commutewatch.monitor_lease DEFAULT VALUES;

CREATE TABLE commutewatch.observations (
    id uuid PRIMARY KEY,
    commute_id uuid NOT NULL REFERENCES commutewatch.commutes ON DELETE CASCADE,
    commute_version bigint NOT NULL,
    run_id uuid NOT NULL,
    observed_at timestamptz NOT NULL,
    target_time timestamptz NOT NULL,
    journey_key text,
    planned_departure timestamptz,
    planned_arrival timestamptz,
    estimated_departure timestamptz,
    estimated_arrival timestamptz,
    delay_minutes double precision,
    cancelled boolean,
    condition text NOT NULL CHECK (condition IN ('NORMAL','WARNING','SEVERE','UNKNOWN')),
    details jsonb NOT NULL,
    UNIQUE (commute_id, run_id)
);
CREATE INDEX observations_history ON commutewatch.observations(commute_id, observed_at DESC, id);
CREATE INDEX observations_journey ON commutewatch.observations(commute_id, journey_key);

CREATE TABLE commutewatch.alerts (
    id uuid PRIMARY KEY,
    commute_id uuid NOT NULL REFERENCES commutewatch.commutes ON DELETE CASCADE,
    event_key text NOT NULL,
    source text NOT NULL,
    type text NOT NULL,
    severity text NOT NULL CHECK (severity IN ('WARNING','SEVERE')),
    title text NOT NULL,
    description text NOT NULL,
    external_reference text,
    status text NOT NULL CHECK (status IN ('NEW','ONGOING','UPDATED','RESOLVED')),
    revision integer NOT NULL DEFAULT 1,
    first_detected_at timestamptz NOT NULL,
    last_observed_at timestamptz NOT NULL,
    resolved_at timestamptz,
    CHECK ((status = 'RESOLVED') = (resolved_at IS NOT NULL))
);
CREATE UNIQUE INDEX alerts_open_event ON commutewatch.alerts(commute_id,event_key) WHERE resolved_at IS NULL;
CREATE INDEX alerts_history ON commutewatch.alerts(commute_id, first_detected_at DESC);

CREATE TABLE commutewatch.notifications (
    id uuid PRIMARY KEY,
    alert_id uuid NOT NULL REFERENCES commutewatch.alerts ON DELETE CASCADE,
    revision integer NOT NULL,
    transition text NOT NULL,
    title text NOT NULL,
    message text NOT NULL,
    created_at timestamptz NOT NULL,
    in_app boolean NOT NULL,
    read_at timestamptz,
    email_status text NOT NULL CHECK (email_status IN
        ('NOT_REQUESTED','DISABLED','PENDING','SENDING','RETRY','SENT','FAILED','CANCELLED')),
    attempts integer NOT NULL DEFAULT 0 CHECK (attempts BETWEEN 0 AND 3),
    next_attempt timestamptz,
    sent_at timestamptz,
    last_error text,
    UNIQUE (alert_id, revision)
);
CREATE INDEX notifications_inbox ON commutewatch.notifications(created_at DESC, id) WHERE in_app;
CREATE INDEX notifications_pending ON commutewatch.notifications(next_attempt)
    WHERE email_status IN ('PENDING','RETRY','SENDING');
