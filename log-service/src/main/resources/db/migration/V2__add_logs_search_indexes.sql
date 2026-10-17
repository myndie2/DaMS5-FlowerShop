-- Consultation des logs du plus récent au plus ancien.
CREATE INDEX logs_timestamp_id_idx
    ON logs (timestamp DESC, id DESC);

-- Recherche des logs d'un service, dans le même ordre.
CREATE INDEX logs_service_timestamp_id_idx
    ON logs (service, timestamp DESC, id DESC);

-- Recherche des logs associés à une trace.
CREATE INDEX logs_trace_timestamp_id_idx
    ON logs (trace_id, timestamp DESC, id DESC);