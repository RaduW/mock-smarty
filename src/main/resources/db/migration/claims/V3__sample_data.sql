-- Sample data for smarty-claims: 12 clients, 20 policies, 60 claims (made up).

INSERT INTO clients (client_number, first_name, last_name, birth_date, email, phone, street, zip_code, city, created_at, last_modified_at)
VALUES
    ('C-00001', 'Anna',    'Gruber',   '1985-03-14', 'anna.gruber@example.com',    '+43 660 1234501', 'Mariahilfer Straße 12',  '1060', 'Wien',       '2023-02-01 09:12:00+01', '2025-06-10 14:30:00+02'),
    ('C-00002', 'Lukas',   'Huber',    '1979-11-02', 'lukas.huber@example.com',    '+43 660 1234502', 'Landstraße 5',           '4020', 'Linz',       '2023-03-15 10:05:00+01', '2023-03-15 10:05:00+01'),
    ('C-00003', 'Sophie',  'Wagner',   '1992-07-21', 'sophie.wagner@example.com',  '+43 660 1234503', 'Getreidegasse 8',        '5020', 'Salzburg',   '2023-04-20 16:45:00+02', '2024-11-02 08:15:00+01'),
    ('C-00004', 'Felix',   'Bauer',    '1968-01-30', NULL,                         '+43 660 1234504', 'Herrengasse 3',          '8010', 'Graz',       '2023-06-02 11:20:00+02', '2023-06-02 11:20:00+02'),
    ('C-00005', 'Marie',   'Pichler',  '2001-09-09', 'marie.pichler@example.com',  NULL,              'Maria-Theresien-Str. 18', '6020', 'Innsbruck', '2023-08-11 13:00:00+02', '2025-01-20 09:40:00+01'),
    ('C-00006', 'David',   'Steiner',  '1974-05-17', 'david.steiner@example.com',  '+43 660 1234506', 'Alter Platz 1',          '9020', 'Klagenfurt', '2023-09-29 08:30:00+02', '2023-09-29 08:30:00+02'),
    ('C-00007', 'Laura',   'Moser',    '1988-12-03', 'laura.moser@example.com',    '+43 660 1234507', 'Wiener Straße 44',       '3100', 'St. Pölten', '2024-01-08 15:10:00+01', '2024-07-19 17:25:00+02'),
    ('C-00008', 'Jakob',   'Mayer',    '1995-04-26', 'jakob.mayer@example.com',    '+43 660 1234508', 'Rathausstraße 7',        '6900', 'Bregenz',    '2024-02-14 10:55:00+01', '2024-02-14 10:55:00+01'),
    ('C-00009', 'Lena',    'Hofer',    '1983-08-08', 'lena.hofer@example.com',     '+43 660 1234509', 'Pfarrgasse 2',           '7000', 'Eisenstadt', '2024-05-03 12:00:00+02', '2025-09-01 11:11:00+02'),
    ('C-00010', 'Paul',    'Leitner',  '1970-02-11', NULL,                         NULL,              'Hauptplatz 9',           '8700', 'Leoben',     '2024-07-22 09:00:00+02', '2024-07-22 09:00:00+02'),
    ('C-00011', 'Emma',    'Fuchs',    '1999-10-15', 'emma.fuchs@example.com',     '+43 660 1234511', 'Schillerstraße 21',      '4600', 'Wels',       '2024-10-10 14:20:00+02', '2025-03-03 16:00:00+01'),
    ('C-00012', 'Tobias',  'Schwarz',  '1965-06-28', 'tobias.schwarz@example.com', '+43 660 1234512', 'Kirchengasse 14',        '2700', 'Wiener Neustadt', '2025-01-15 08:45:00+01', '2025-01-15 08:45:00+01');

-- 20 policies, round-robin over the clients
INSERT INTO policies (policy_number, client_id, mandant, product, status, start_date, end_date, annual_premium, created_at, last_modified_at)
SELECT 'POL-' || lpad(g::text, 7, '0'),
       (SELECT id FROM clients WHERE client_number = 'C-' || lpad(((g - 1) % 12 + 1)::text, 5, '0')),
       (ARRAY[110, 120, 130])[g % 3 + 1],
       (ARRAY['HOUSEHOLD', 'CAR', 'LIABILITY', 'LEGAL_PROTECTION'])[g % 4 + 1],
       CASE WHEN g % 9 = 0 THEN 'CANCELLED' WHEN g % 7 = 0 THEN 'EXPIRED' ELSE 'ACTIVE' END,
       start_date,
       CASE WHEN g % 9 = 0 OR g % 7 = 0 THEN start_date + 365 END,
       round((180 + (g * 73) % 1400)::numeric + 0.90, 2),
       start_date - interval '10 days' + interval '9 hours',
       start_date - interval '10 days' + interval '9 hours' + (g % 5) * interval '37 days'
FROM generate_series(1, 20) AS g,
     LATERAL (SELECT date '2024-01-01' + g * 23 AS start_date) AS d;

-- 60 claims, round-robin over the policies
INSERT INTO claims (claim_number, policy_id, mandant, status, loss_date, reported_at, description, estimated_amount,
                    version, created_at, last_modified_at)
SELECT 'CL-2026-' || (112000 + g),
       p.id,
       p.mandant,
       (ARRAY['OPEN', 'IN_REVIEW', 'APPROVED', 'REJECTED', 'PAID'])[g % 5 + 1],
       loss_date,
       reported_at,
       (ARRAY['Water damage in kitchen', 'Rear-end collision on A23', 'Storm damage to roof', 'Stolen bicycle',
              'Broken window after hail', 'Laptop damaged by power surge', 'Burst pipe in basement',
              'Parking damage, other party unknown'])[g % 8 + 1],
       CASE WHEN g % 7 = 0 THEN NULL ELSE round((150 + (g * 397) % 24000)::numeric + (g % 100) / 100.0, 2) END,
       1 + g % 4,
       reported_at,
       reported_at + (g % 10) * interval '1 day' + (g % 6) * interval '1 hour'
FROM generate_series(1, 60) AS g
     JOIN policies p ON p.policy_number = 'POL-' || lpad(((g - 1) % 20 + 1)::text, 7, '0'),
     LATERAL (SELECT date '2026-01-03' + g * 4 AS loss_date) AS l,
     LATERAL (SELECT (l.loss_date + 1) + interval '8 hours' + (g % 9) * interval '1 hour' AS reported_at) AS r;
