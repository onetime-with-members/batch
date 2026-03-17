-- MySQL schema for batch tests

CREATE TABLE IF NOT EXISTS users (
    users_id     BIGINT AUTO_INCREMENT PRIMARY KEY,
    email        VARCHAR(255) NOT NULL,
    nickname     VARCHAR(255) NOT NULL,
    status       VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    created_date DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
);

CREATE TABLE IF NOT EXISTS events (
    events_id    BIGINT AUTO_INCREMENT PRIMARY KEY,
    title        VARCHAR(255),
    status       VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    confirmed_at DATETIME(6)  NULL,
    created_date DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
);

CREATE TABLE IF NOT EXISTS event_participations (
    event_participations_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    users_id     BIGINT       NOT NULL,
    events_id    BIGINT       NOT NULL,
    event_status VARCHAR(50)  NOT NULL,
    created_date DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
);

CREATE TABLE IF NOT EXISTS email_logs (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id       BIGINT       NOT NULL,
    recipient     VARCHAR(255) NOT NULL,
    subject       VARCHAR(500) NOT NULL,
    content       TEXT,
    content_type  VARCHAR(10),
    status        VARCHAR(20)  NOT NULL,
    error_message TEXT,
    target_group  VARCHAR(50),
    sent_at       DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
);

CREATE TABLE IF NOT EXISTS refresh_token (
    refresh_token_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    users_id         BIGINT       NOT NULL,
    token            VARCHAR(500),
    last_used_at     DATETIME(6)  NULL
);
