-- @database smarty
-- SQL on mock-smarty's PostgreSQL (schemas claims, document_provider, integration), read-only, as PostgreSQL
-- writes it. A query window shows one result: that of the last statement returning rows. So one example
-- runs (the first), the others wait in /* … */ comments: to try one, put it in place of the first, or move
-- its /* and */ around the first one. Claim numbers are examples: change them to ones you look at.
-- -- @view first shows the first row only, a column per line (try it with the first example).

-- A claim with its policy and client: joins over three tables
select c.claim_number, c.status, c.loss_date, c.estimated_amount, c.currency,
       p.policy_number, p.product, p.status as policy_status,
       cl.client_number, cl.first_name || ' ' || cl.last_name as client, cl.city
from claims.claims c
join claims.policies p on p.id = c.policy_id
join claims.clients cl on cl.id = p.client_id
order by c.created_at desc
limit 20

/* Filter, sort and limit: the open claims over 1000, biggest first
select claim_number, status, estimated_amount, description, created_at
from claims.claims
where status = 'OPEN' and estimated_amount > 1000
order by estimated_amount desc
limit 50
*/

/* Search text, ignoring case: claims mentioning water
select claim_number, status, description
from claims.claims
where description ilike '%water%'
order by created_at desc
*/

/* Group and count: claims per status, with their amounts
select status, count(*) as claims, sum(estimated_amount) as total, round(avg(estimated_amount), 2) as average
from claims.claims
group by status
order by claims desc
*/

/* Time: what changed in the last hour, newest first (now() and intervals)
select claim_number, status, version, last_modified_at, now() - last_modified_at as ago
from claims.claims
where last_modified_at > now() - interval '1 hour'
order by last_modified_at desc
*/

/* Across schemas: each claim with the number of its documents (left join: claims without any show 0)
select c.claim_number, c.status, count(d.id) as documents, max(d.created_at) as last_document
from claims.claims c
left join document_provider.documents d on d.claim_number = c.claim_number
group by c.claim_number, c.status
order by documents desc, c.claim_number
limit 50
*/

/* The newest row per group: each claim's latest document (distinct on)
select distinct on (claim_number) claim_number, file_name, document_type, status, created_at
from document_provider.documents
order by claim_number, created_at desc
*/

/* A window function: documents numbered per claim, and the claim's total next to each
select claim_number, file_name, created_at,
       row_number() over (partition by claim_number order by created_at) as nr,
       count(*) over (partition by claim_number) as of_claim
from document_provider.documents
order by claim_number, nr
*/

/* A CTE (with): clients with more than one policy, and their policies
with busy as (
  select client_id from claims.policies group by client_id having count(*) > 1
)
select cl.client_number, cl.last_name, p.policy_number, p.product, p.annual_premium
from busy
join claims.clients cl on cl.id = busy.client_id
join claims.policies p on p.client_id = busy.client_id
order by cl.client_number, p.policy_number
*/

/* JSON: fields of the Nexa messages' payload (jsonb: -> gives JSON, ->> text)
select message_type, status, claim_number, payload ->> 'claimNumber' as in_payload, payload, created_at
from integration.nexa
order by created_at desc
limit 20
*/

/* Consistency: documents whose claim doesn't exist (not exists), and archived documents without a document
select 'document without claim' as problem, d.id::text as id, d.claim_number
from document_provider.documents d
where not exists (select 1 from claims.claims c where c.claim_number = d.claim_number)
union all
select 'archive entry without document', m.dms_document_id, m.claim_number
from integration.dms m
where not exists (select 1 from document_provider.documents d where d.id = m.document_id)
*/

/* One claim's whole story, as one time line over three schemas (union all, ordered by time)
select created_at as at, 'claim created' as what, status as detail
from claims.claims where claim_number = 'CL-2026-112001'
union all
select created_at, 'document ' || document_type, file_name
from document_provider.documents where claim_number = 'CL-2026-112001'
union all
select created_at, 'nexa ' || message_type, status
from integration.nexa where claim_number = 'CL-2026-112001'
union all
select created_at, 'archived', archive_status
from integration.dms where claim_number = 'CL-2026-112001'
order by at
*/

/* The database itself: tables with their row counts and sizes
select schemaname as schema, relname as table, n_live_tup as rows,
       pg_size_pretty(pg_total_relation_size(relid)) as size
from pg_stat_user_tables
where schemaname in ('claims', 'document_provider', 'integration')
order by schemaname, relname
*/
