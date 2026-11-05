-- Sample data for smarty-integration: 40 Nexa messages, 30 DMS archive entries, 20 POSS policies (made up).

INSERT INTO nexa (claim_number, direction, message_type, status, attempts, last_error, payload, created_at, last_modified_at)
SELECT claim_number,
       CASE WHEN message_type IN ('ASSESSMENT_RECEIVED', 'PAYMENT_CONFIRMED') THEN 'INBOUND' ELSE 'OUTBOUND' END,
       message_type,
       status,
       CASE status WHEN 'FAILED' THEN 3 WHEN 'PENDING' THEN 0 ELSE 1 END,
       CASE WHEN status = 'FAILED' THEN 'Nexa returned 503 Service Unavailable' END,
       jsonb_strip_nulls(jsonb_build_object('claimNumber', claim_number, 'type', message_type,
                          'amount', CASE WHEN message_type = 'PAYMENT_CONFIRMED' THEN 250 + (g * 131) % 9000 END)),
       sent_at,
       sent_at + CASE WHEN status = 'PENDING' THEN interval '0' ELSE (1 + g % 5) * interval '1 minute' END
FROM generate_series(1, 40) AS g,
     LATERAL (SELECT 'CL-2026-' || (112000 + (g - 1) % 60 + 1) AS claim_number,
                     (ARRAY['CLAIM_REPORTED', 'ASSESSMENT_REQUESTED', 'ASSESSMENT_RECEIVED', 'PAYMENT_CONFIRMED'])[g % 4 + 1] AS message_type,
                     (ARRAY['ACKNOWLEDGED', 'ACKNOWLEDGED', 'SENT', 'PENDING', 'ACKNOWLEDGED', 'FAILED'])[g % 6 + 1] AS status,
                     timestamptz '2026-01-06 08:00:00+01' + g * interval '5 days 2 hours' AS sent_at) AS m;

INSERT INTO dms (dms_document_id, document_id, claim_number, document_class, archive_status, archived_at,
                 retention_until, created_at, last_modified_at)
SELECT CASE WHEN archive_status = 'ARCHIVED' THEN 'DMS-' || lpad((4700 + g)::text, 7, '0') END,
       gen_random_uuid(),
       'CL-2026-' || (112000 + (g * 2 - 1) % 60 + 1),
       'CLAIM/' || (ARRAY['PHOTO', 'POLICE_REPORT', 'INVOICE', 'REPAIR_ESTIMATE', 'MEDICAL_REPORT'])[g % 5 + 1],
       archive_status,
       CASE WHEN archive_status = 'ARCHIVED' THEN queued_at + interval '3 hours' END,
       (queued_at + interval '10 years')::date,
       queued_at,
       queued_at + CASE WHEN archive_status = 'QUEUED' THEN interval '0' ELSE interval '3 hours' END
FROM generate_series(1, 30) AS g,
     LATERAL (SELECT (ARRAY['ARCHIVED', 'ARCHIVED', 'ARCHIVED', 'TRANSFERRED', 'QUEUED', 'FAILED'])[g % 6 + 1] AS archive_status,
                     timestamptz '2026-01-07 22:00:00+01' + g * interval '6 days' AS queued_at) AS d;

INSERT INTO poss (policy_number, poss_contract_id, agent_code, sync_status, last_synced_at, premium_in_poss,
                  created_at, last_modified_at)
SELECT 'POL-' || lpad(g::text, 7, '0'),
       'PV-2024-' || lpad((g * 17)::text, 6, '0'),
       'AG' || lpad((g % 6 + 1)::text, 3, '0'),
       sync_status,
       CASE WHEN sync_status = 'ERROR' THEN NULL ELSE synced_at END,
       -- same premium as smarty-claims' policies, except where POSS is out of sync
       round((180 + (g * 73) % 1400)::numeric + 0.90 + CASE WHEN sync_status = 'OUT_OF_SYNC' THEN 24 ELSE 0 END, 2),
       timestamptz '2024-01-01 06:00:00+01' + g * interval '23 days',
       synced_at
FROM generate_series(1, 20) AS g,
     LATERAL (SELECT CASE WHEN g % 8 = 0 THEN 'ERROR' WHEN g % 5 = 0 THEN 'OUT_OF_SYNC' ELSE 'IN_SYNC' END AS sync_status,
                     timestamptz '2026-10-01 02:00:00+02' + (g % 30) * interval '1 day' AS synced_at) AS s;
