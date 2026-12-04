CREATE TABLE oauth_transaction
(
    transaction_id         UUID PRIMARY KEY,
    state_hash             BYTEA        NOT NULL UNIQUE,
    browser_binding_hash   BYTEA        NOT NULL,
    pkce_verifier_encrypted BYTEA       NOT NULL,
    mode                   VARCHAR(16)   NOT NULL,
    created_at             TIMESTAMPTZ  NOT NULL,
    expires_at             TIMESTAMPTZ  NOT NULL,
    consumed_at            TIMESTAMPTZ,
    CONSTRAINT ck_oauth_transaction_state_hash_length
        CHECK (octet_length(state_hash) = 32),
    CONSTRAINT ck_oauth_transaction_browser_binding_hash_length
        CHECK (octet_length(browser_binding_hash) = 32),
    CONSTRAINT ck_oauth_transaction_pkce_verifier_not_empty
        CHECK (octet_length(pkce_verifier_encrypted) > 0),
    CONSTRAINT ck_oauth_transaction_mode
        CHECK (mode IN ('LOGIN', 'REGISTER')),
    CONSTRAINT ck_oauth_transaction_expiry
        CHECK (expires_at > created_at),
    CONSTRAINT ck_oauth_transaction_consumed_at
        CHECK (consumed_at IS NULL OR consumed_at BETWEEN created_at AND expires_at)
);

CREATE INDEX idx_oauth_transaction_expires_at
    ON oauth_transaction (expires_at, transaction_id);

CREATE TABLE refresh_token_family
(
    family_id         UUID PRIMARY KEY,
    user_id           UUID         NOT NULL,
    created_at        TIMESTAMPTZ  NOT NULL,
    expires_at        TIMESTAMPTZ  NOT NULL,
    revoked_at        TIMESTAMPTZ,
    revocation_reason VARCHAR(64),
    CONSTRAINT fk_refresh_token_family_user
        FOREIGN KEY (user_id) REFERENCES "user" (user_id) ON DELETE CASCADE,
    CONSTRAINT ck_refresh_token_family_expiry
        CHECK (expires_at > created_at),
    CONSTRAINT ck_refresh_token_family_revoked_at
        CHECK (revoked_at IS NULL OR revoked_at >= created_at),
    CONSTRAINT ck_refresh_token_family_revocation_reason
        CHECK ((revoked_at IS NULL AND revocation_reason IS NULL)
            OR (revoked_at IS NOT NULL AND revocation_reason IS NOT NULL))
);

CREATE INDEX idx_refresh_token_family_expires_at
    ON refresh_token_family (expires_at, family_id);

CREATE INDEX idx_refresh_token_family_revoked_at
    ON refresh_token_family (revoked_at, family_id)
    WHERE revoked_at IS NOT NULL;

CREATE TABLE refresh_token
(
    token_id      UUID PRIMARY KEY,
    family_id     UUID        NOT NULL,
    token_hash    BYTEA       NOT NULL UNIQUE,
    issued_at     TIMESTAMPTZ NOT NULL,
    expires_at    TIMESTAMPTZ NOT NULL,
    consumed_at   TIMESTAMPTZ,
    CONSTRAINT fk_refresh_token_family
        FOREIGN KEY (family_id) REFERENCES refresh_token_family (family_id) ON DELETE CASCADE,
    CONSTRAINT ck_refresh_token_hash_length
        CHECK (octet_length(token_hash) = 32),
    CONSTRAINT ck_refresh_token_expiry
        CHECK (expires_at > issued_at),
    CONSTRAINT ck_refresh_token_consumed_at
        CHECK (consumed_at IS NULL OR consumed_at BETWEEN issued_at AND expires_at)
);

CREATE INDEX idx_refresh_token_family_id
    ON refresh_token (family_id);

CREATE INDEX idx_refresh_token_expires_at
    ON refresh_token (expires_at, token_id);

CREATE UNIQUE INDEX uq_refresh_token_family_active
    ON refresh_token (family_id)
    WHERE consumed_at IS NULL;

CREATE TABLE auth_rate_limit_counter
(
    counter_id       UUID PRIMARY KEY,
    counter_scope    VARCHAR(64)  NOT NULL,
    subject_hash     BYTEA        NOT NULL,
    window_started_at TIMESTAMPTZ NOT NULL,
    request_count    BIGINT       NOT NULL DEFAULT 0,
    expires_at       TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uq_auth_rate_limit_counter_window
        UNIQUE (counter_scope, subject_hash, window_started_at),
    CONSTRAINT ck_auth_rate_limit_counter_scope_not_blank
        CHECK (length(trim(counter_scope)) > 0),
    CONSTRAINT ck_auth_rate_limit_counter_subject_hash_length
        CHECK (octet_length(subject_hash) = 32),
    CONSTRAINT ck_auth_rate_limit_counter_request_count
        CHECK (request_count >= 0),
    CONSTRAINT ck_auth_rate_limit_counter_expiry
        CHECK (expires_at > window_started_at)
);

CREATE INDEX idx_auth_rate_limit_counter_expires_at
    ON auth_rate_limit_counter (expires_at, counter_id);
