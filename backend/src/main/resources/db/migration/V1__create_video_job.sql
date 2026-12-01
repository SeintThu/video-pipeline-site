CREATE TABLE video_job (
    id BIGSERIAL PRIMARY KEY,
    source_url VARCHAR(2048) NOT NULL UNIQUE,
    status VARCHAR(32) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    chat_id VARCHAR(256),
    tiktok_publish_id VARCHAR(256),
    error_message VARCHAR(2000)
);
