-- smarty-integration: what smarty exchanges with external systems, one table per system.
--   nexa  messages with Nexa, the external claims-handling partner (assessments, payments)
--   dms   documents handed to the DMS (document management system) for archiving
--   poss  policies synchronised with POSS, the policy / point-of-sale system
-- claim_number, policy_number and document_id refer to other services' databases (no foreign keys).
-- created_at and last_modified_at as in every table; a trigger sets last_modified_at on every update.

CREATE FUNCTION set_last_modified_at() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    NEW.last_modified_at := now();
    RETURN NEW;
END
$$;

CREATE TABLE nexa (
    id               bigserial    PRIMARY KEY,
    message_id       uuid         NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    claim_number     varchar(20)  NOT NULL,
    direction        varchar(10)  NOT NULL,              -- OUTBOUND (to Nexa), INBOUND (from Nexa)
    message_type     varchar(40)  NOT NULL,              -- CLAIM_REPORTED, ASSESSMENT_REQUESTED, ASSESSMENT_RECEIVED, PAYMENT_CONFIRMED
    status           varchar(20)  NOT NULL,              -- PENDING, SENT, ACKNOWLEDGED, FAILED
    attempts         integer      NOT NULL DEFAULT 0,
    last_error       text,
    payload          jsonb        NOT NULL,
    created_at       timestamptz  NOT NULL DEFAULT now(),
    last_modified_at timestamptz  NOT NULL DEFAULT now()
);

CREATE TABLE dms (
    id               bigserial    PRIMARY KEY,
    dms_document_id  varchar(20)  UNIQUE,                -- assigned by the DMS once archived, e.g. DMS-0004711
    document_id      uuid         NOT NULL,              -- smarty-document-provider's documents.id
    claim_number     varchar(20)  NOT NULL,
    document_class   varchar(40)  NOT NULL,              -- the DMS's classification, e.g. CLAIM/PHOTO
    archive_status   varchar(20)  NOT NULL,              -- QUEUED, TRANSFERRED, ARCHIVED, FAILED
    archived_at      timestamptz,
    retention_until  date         NOT NULL,
    created_at       timestamptz  NOT NULL DEFAULT now(),
    last_modified_at timestamptz  NOT NULL DEFAULT now()
);

CREATE TABLE poss (
    id               bigserial    PRIMARY KEY,
    policy_number    varchar(20)  NOT NULL UNIQUE,
    poss_contract_id varchar(20)  NOT NULL UNIQUE,       -- the contract id in POSS, e.g. PV-2024-000017
    agent_code       varchar(10)  NOT NULL,              -- sales agent in POSS
    sync_status      varchar(20)  NOT NULL,              -- IN_SYNC, OUT_OF_SYNC, ERROR
    last_synced_at   timestamptz,
    premium_in_poss  numeric(10, 2) NOT NULL,            -- the premium POSS has, to spot differences
    created_at       timestamptz  NOT NULL DEFAULT now(),
    last_modified_at timestamptz  NOT NULL DEFAULT now()
);

CREATE INDEX nexa_claim_number ON nexa (claim_number);
CREATE INDEX dms_claim_number ON dms (claim_number);

CREATE TRIGGER nexa_last_modified_at BEFORE UPDATE ON nexa
    FOR EACH ROW EXECUTE FUNCTION set_last_modified_at();
CREATE TRIGGER dms_last_modified_at BEFORE UPDATE ON dms
    FOR EACH ROW EXECUTE FUNCTION set_last_modified_at();
CREATE TRIGGER poss_last_modified_at BEFORE UPDATE ON poss
    FOR EACH ROW EXECUTE FUNCTION set_last_modified_at();
