-- smarty-document-provider: the documents uploaded to claims. The files themselves are in the S3 bucket
-- (bucket / object_key); claim_number refers to smarty-claims (another service's database: no foreign key).
-- created_at and last_modified_at as in every table; a trigger sets last_modified_at on every update.

CREATE FUNCTION set_last_modified_at() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    NEW.last_modified_at := now();
    RETURN NEW;
END
$$;

CREATE TABLE documents (
    id               uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    claim_number     varchar(20)  NOT NULL,              -- e.g. CL-2026-112001
    document_type    varchar(30)  NOT NULL,              -- PHOTO, POLICE_REPORT, INVOICE, REPAIR_ESTIMATE, MEDICAL_REPORT
    file_name        varchar(255) NOT NULL,
    content_type     varchar(100) NOT NULL,
    size_bytes       bigint       NOT NULL,
    bucket           varchar(63)  NOT NULL,
    object_key       varchar(1024) NOT NULL,
    sha256           char(64)     NOT NULL,
    status           varchar(20)  NOT NULL,              -- UPLOADED, SCANNED, ARCHIVED, REJECTED
    uploaded_by      varchar(80)  NOT NULL,              -- client number, or the clerk's user name
    created_at       timestamptz  NOT NULL DEFAULT now(),
    last_modified_at timestamptz  NOT NULL DEFAULT now(),
    UNIQUE (bucket, object_key)
);

CREATE INDEX documents_claim_number ON documents (claim_number);

CREATE TRIGGER documents_last_modified_at BEFORE UPDATE ON documents
    FOR EACH ROW EXECUTE FUNCTION set_last_modified_at();
