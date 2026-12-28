CREATE TABLE commutewatch.archive_imports (
    id uuid PRIMARY KEY,
    filename text NOT NULL,
    started_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    completed_at timestamptz,
    from_date date,
    to_date date,
    rows_read bigint NOT NULL DEFAULT 0,
    selected bigint NOT NULL DEFAULT 0,
    inserted bigint NOT NULL DEFAULT 0,
    status text NOT NULL CHECK (status IN ('RUNNING','COMPLETE','FAILED'))
);

CREATE TABLE commutewatch.archive_stops (
    stop_id bigint PRIMARY KEY CHECK (stop_id > 0),
    service_id bigint NOT NULL CHECK (service_id > 0),
    service_date date NOT NULL,
    station_code varchar(16) NOT NULL,
    station_name text NOT NULL,
    arrival timestamptz,
    departure timestamptz,
    arrival_delay integer,
    arrival_cancelled boolean,
    departure_cancelled boolean,
    service_cancelled boolean NOT NULL,
    import_id uuid NOT NULL REFERENCES commutewatch.archive_imports,
    CHECK (arrival IS NOT NULL OR departure IS NOT NULL)
);
CREATE INDEX archive_station_date ON commutewatch.archive_stops(station_code,service_date,service_id);
CREATE INDEX archive_service ON commutewatch.archive_stops(service_id,service_date);
CREATE INDEX archive_source ON commutewatch.archive_stops(import_id);
