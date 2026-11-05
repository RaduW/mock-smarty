-- smarty-claims: clients, their policies and the claims made on them.
-- Every table has created_at and last_modified_at; a trigger sets last_modified_at on every update.

CREATE FUNCTION set_last_modified_at() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    NEW.last_modified_at := now();
    RETURN NEW;
END
$$;

CREATE TABLE clients (
    id               bigserial    PRIMARY KEY,
    client_number    varchar(20)  NOT NULL UNIQUE,      -- e.g. C-00001
    first_name       varchar(80)  NOT NULL,
    last_name        varchar(80)  NOT NULL,
    birth_date       date         NOT NULL,
    email            varchar(200),
    phone            varchar(40),
    street           varchar(200) NOT NULL,
    zip_code         varchar(10)  NOT NULL,
    city             varchar(80)  NOT NULL,
    country          char(2)      NOT NULL DEFAULT 'AT',
    created_at       timestamptz  NOT NULL DEFAULT now(),
    last_modified_at timestamptz  NOT NULL DEFAULT now()
);

CREATE TABLE policies (
    id               bigserial     PRIMARY KEY,
    policy_number    varchar(20)   NOT NULL UNIQUE,     -- e.g. POL-0000001
    client_id        bigint        NOT NULL REFERENCES clients (id),
    mandant          integer       NOT NULL,            -- 110, 120 or 130
    product          varchar(40)   NOT NULL,            -- HOUSEHOLD, CAR, LIABILITY, LEGAL_PROTECTION
    status           varchar(20)   NOT NULL,            -- ACTIVE, CANCELLED, EXPIRED
    start_date       date          NOT NULL,
    end_date         date,
    annual_premium   numeric(10, 2) NOT NULL,
    currency         char(3)       NOT NULL DEFAULT 'EUR',
    created_at       timestamptz   NOT NULL DEFAULT now(),
    last_modified_at timestamptz   NOT NULL DEFAULT now()
);

CREATE TABLE claims (
    id               bigserial     PRIMARY KEY,
    claim_number     varchar(20)   NOT NULL UNIQUE,     -- e.g. CL-2026-112001
    policy_id        bigint        NOT NULL REFERENCES policies (id),
    mandant          integer       NOT NULL,
    status           varchar(20)   NOT NULL,            -- OPEN, IN_REVIEW, APPROVED, REJECTED, PAID
    loss_date        date          NOT NULL,
    reported_at      timestamptz   NOT NULL,
    description      text          NOT NULL,
    estimated_amount numeric(12, 2),                    -- null until estimated
    currency         char(3)       NOT NULL DEFAULT 'EUR',
    version          integer       NOT NULL DEFAULT 1,  -- optimistic locking
    created_at       timestamptz   NOT NULL DEFAULT now(),
    last_modified_at timestamptz   NOT NULL DEFAULT now()
);

CREATE INDEX policies_client_id ON policies (client_id);
CREATE INDEX claims_policy_id ON claims (policy_id);
CREATE INDEX claims_status ON claims (status);

CREATE TRIGGER clients_last_modified_at BEFORE UPDATE ON clients
    FOR EACH ROW EXECUTE FUNCTION set_last_modified_at();
CREATE TRIGGER policies_last_modified_at BEFORE UPDATE ON policies
    FOR EACH ROW EXECUTE FUNCTION set_last_modified_at();
CREATE TRIGGER claims_last_modified_at BEFORE UPDATE ON claims
    FOR EACH ROW EXECUTE FUNCTION set_last_modified_at();
