-- Sample data for smarty-document-provider: 45 documents for the sample claims (made up).
INSERT INTO documents (id, claim_number, document_type, file_name, content_type, size_bytes, bucket, object_key, sha256,
                       status, uploaded_by, created_at, last_modified_at)
SELECT id,
       claim_number,
       t.document_type,
       t.file_name,
       t.content_type,
       t.min_kb * 1024 + (g * 7919) % (t.range_kb * 1024),
       'claim-documents',
       claim_number || '/' || id || '/' || t.file_name,
       encode(sha256(convert_to(id::text, 'UTF8')), 'hex'),
       (ARRAY['UPLOADED', 'SCANNED', 'SCANNED', 'ARCHIVED', 'REJECTED'])[g % 5 + 1],
       CASE WHEN g % 3 = 0 THEN 'clerk.' || (ARRAY['mueller', 'novak', 'berger'])[g % 3 + 1]
            ELSE 'C-' || lpad((g % 12 + 1)::text, 5, '0') END,
       uploaded_at,
       uploaded_at + (g % 4) * interval '2 hours' + (g % 3) * interval '1 day'
FROM generate_series(1, 45) AS g,
     LATERAL (SELECT gen_random_uuid() AS id,
                     'CL-2026-' || (112000 + (g - 1) % 60 + 1) AS claim_number,
                     timestamptz '2026-01-05 10:00:00+01' + g * interval '4 days 3 hours' AS uploaded_at) AS d,
     LATERAL (SELECT * FROM (VALUES
                 (0, 'PHOTO',           'damage-photo.jpg',     'image/jpeg',       300, 3700),
                 (1, 'POLICE_REPORT',   'police-report.pdf',    'application/pdf',   80,  820),
                 (2, 'INVOICE',         'invoice.pdf',          'application/pdf',   40,  260),
                 (3, 'REPAIR_ESTIMATE', 'repair-estimate.json', 'application/json',   1,   19),
                 (4, 'MEDICAL_REPORT',  'medical-report.pdf',   'application/pdf',  120,  600)
              ) AS v (n, document_type, file_name, content_type, min_kb, range_kb)
              WHERE v.n = g % 5) AS t;
