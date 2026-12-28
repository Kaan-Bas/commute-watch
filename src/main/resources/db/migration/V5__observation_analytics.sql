CREATE INDEX observations_departure ON commutewatch.observations(commute_id, planned_departure)
    WHERE journey_key IS NOT NULL;
CREATE INDEX observations_expiry ON commutewatch.observations(observed_at, id);
