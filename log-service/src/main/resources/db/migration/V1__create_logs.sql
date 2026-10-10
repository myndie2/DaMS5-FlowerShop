CREATE TABLE logs (
                      id UUID PRIMARY KEY,
                      timestamp TIMESTAMPTZ NOT NULL,
                      service VARCHAR(100) NOT NULL,
                      level VARCHAR(5) NOT NULL,
                      message TEXT NOT NULL,
                      environment VARCHAR(50) NOT NULL,
                      trace_id VARCHAR(32),

                      CONSTRAINT logs_level_check
                          CHECK (level IN ('INFO', 'WARN', 'ERROR'))
);