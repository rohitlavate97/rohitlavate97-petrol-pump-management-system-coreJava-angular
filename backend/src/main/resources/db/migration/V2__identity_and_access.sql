-- =====================================================================
-- V2 - Identity and access
-- Users, roles, permissions, refresh and password-reset tokens, audit log.
-- Seeds the five roles (registration needs CUSTOMER). Permissions and the
-- role-permission mapping are seeded in V3 (Phase 8).
-- =====================================================================

CREATE TABLE roles (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code        VARCHAR(30)  NOT NULL CONSTRAINT roles_code_key UNIQUE,
    name        VARCHAR(60)  NOT NULL,
    description VARCHAR(255),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE permissions (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code        VARCHAR(60)  NOT NULL CONSTRAINT permissions_code_key UNIQUE,
    description VARCHAR(255),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE users (
    id                    BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    -- Stored lower-case (normalized by the application, enforced here), so the unique
    -- indexes below make usernames and e-mails case-insensitively unique.
    username              VARCHAR(50)  NOT NULL CONSTRAINT users_username_lowercase CHECK (username = lower(username)),
    email                 VARCHAR(254) NOT NULL CONSTRAINT users_email_lowercase CHECK (email = lower(email)),
    -- bcrypt output is 60 characters; room left for a future algorithm prefix.
    password_hash         VARCHAR(100) NOT NULL,
    full_name             VARCHAR(100) NOT NULL,
    phone                 VARCHAR(10)  CONSTRAINT users_phone_format CHECK (phone ~ '^[6-9][0-9]{9}$'),
    status                VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE'
                                       CONSTRAINT users_status_check CHECK (status IN ('ACTIVE', 'LOCKED', 'DISABLED')),
    failed_login_attempts INTEGER      NOT NULL DEFAULT 0 CONSTRAINT users_failed_attempts_check CHECK (failed_login_attempts >= 0),
    last_login_at         TIMESTAMPTZ,
    created_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted_at            TIMESTAMPTZ
);

-- Partial unique indexes: a soft-deleted account frees its username and e-mail.
CREATE UNIQUE INDEX users_username_key ON users (username) WHERE deleted_at IS NULL;
CREATE UNIQUE INDEX users_email_key    ON users (email)    WHERE deleted_at IS NULL;

CREATE TABLE user_roles (
    user_id BIGINT NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    role_id BIGINT NOT NULL REFERENCES roles (id),
    PRIMARY KEY (user_id, role_id)
);
-- The primary key indexes (user_id, role_id); "which users have role X" needs role_id first.
CREATE INDEX user_roles_role_id_idx ON user_roles (role_id);

CREATE TABLE role_permissions (
    role_id       BIGINT NOT NULL REFERENCES roles (id) ON DELETE CASCADE,
    permission_id BIGINT NOT NULL REFERENCES permissions (id) ON DELETE CASCADE,
    PRIMARY KEY (role_id, permission_id)
);
CREATE INDEX role_permissions_permission_id_idx ON role_permissions (permission_id);

-- Tokens are random values given to the client; only their SHA-256 hash (64 hex chars) is
-- stored, so a database leak does not leak usable tokens.
CREATE TABLE refresh_tokens (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id        BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash     CHAR(64)     NOT NULL CONSTRAINT refresh_tokens_token_hash_key UNIQUE,
    -- All tokens descending from one login share a family; reuse of a rotated token revokes it.
    family_id      UUID         NOT NULL,
    expires_at     TIMESTAMPTZ  NOT NULL,
    revoked_at     TIMESTAMPTZ,
    replaced_by_id BIGINT       REFERENCES refresh_tokens (id),
    user_agent     VARCHAR(255),
    ip_address     VARCHAR(45),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX refresh_tokens_user_id_idx   ON refresh_tokens (user_id);
CREATE INDEX refresh_tokens_family_id_idx ON refresh_tokens (family_id);

CREATE TABLE password_reset_tokens (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash CHAR(64)    NOT NULL CONSTRAINT password_reset_tokens_token_hash_key UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    used_at    TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX password_reset_tokens_user_id_idx ON password_reset_tokens (user_id);

-- Append-only record of who changed what.
CREATE TABLE audit_logs (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    actor_user_id BIGINT      REFERENCES users (id),
    action        VARCHAR(60) NOT NULL,
    entity_type   VARCHAR(60) NOT NULL,
    entity_id     BIGINT,
    changes       JSONB,
    request_id    VARCHAR(64),
    ip_address    VARCHAR(45),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX audit_logs_entity_idx     ON audit_logs (entity_type, entity_id);
CREATE INDEX audit_logs_created_at_idx ON audit_logs (created_at);
CREATE INDEX audit_logs_actor_idx      ON audit_logs (actor_user_id);

INSERT INTO roles (code, name, description) VALUES
    ('SUPER_ADMIN', 'Super administrator', 'Everything, including user and role administration'),
    ('ADMIN',       'Administrator',       'All business modules and user management'),
    ('MANAGER',     'Manager',             'Day-to-day operations, approvals and reports'),
    ('EMPLOYEE',    'Employee',            'Sales, meter readings, own attendance and leave'),
    ('CUSTOMER',    'Customer',            'Own profile, feedback and complaints');
