-- @bucket docs = mock-smarty/claim-documents
-- @bucket one = mock-smarty/claim-documents/CL-2026-112030/
-- SQL on bucket listings (DuckDB). Each @bucket line lists a bucket, or only the keys under a prefix (listed on
-- S3's side, so it's quicker), into a table: key, size, last_modified, etag, storage_class. Not the objects'
-- contents. Here: docs, the whole bucket, and one, the files of one claim (change its claim number).
-- A query window shows one result: that of the last statement returning rows. So one example runs (the
-- first), the others wait in /* … */ comments: to try one, put it in place of the first, or move its /* and
-- */ around the first one. smarty-document-provider stores files as <claim>/<document id>/<file name>.

-- The newest files, their keys split into claim, document and file name
select split_part(key, '/', 1) as claim, split_part(key, '/', 2) as document, split_part(key, '/', 3) as file,
       round(size / 1024, 1) as kb, last_modified
from docs
order by last_modified desc
limit 50

/* The files of one claim: the table of the second @bucket line
select key, size, last_modified
from one
order by last_modified desc
*/

/* Group and count: files and bytes per claim
select split_part(key, '/', 1) as claim, count(*) as files, sum(size) as bytes, max(last_modified) as last_upload
from docs
group by claim
order by files desc
*/

/* By file type: the extension of the key
select lower(regexp_extract(key, '\.([^./]+)$', 1)) as extension, count(*) as files, sum(size) as bytes
from docs
group by extension
order by files desc
*/

/* The biggest files
select key, size, last_modified
from docs
order by size desc
limit 10
*/

/* Time: uploaded in the last hour
select key, size, last_modified, now() - last_modified as ago
from docs
where last_modified > now() - interval 1 hour
order by last_modified desc
*/

/* Keys that don't follow <claim>/<document id>/<file name> (e.g. something put there by hand)
select key, size, last_modified
from docs
where not regexp_matches(key, '^CL-\d{4}-\d+/[0-9a-f-]{36}/[^/]+$')
*/

/* The same content more than once: the etag is the content's hash (for objects uploaded in one part)
select etag, count(*) as copies, list(key) as keys
from docs
group by etag
having count(*) > 1
*/

/* A pattern on keys: file names with "report" in them (ilike ignores case)
select key, size
from docs
where split_part(key, '/', 3) ilike '%report%'
order by key
*/
