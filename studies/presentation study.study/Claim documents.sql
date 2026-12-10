-- @bucket docs = mock-smarty/claim-documents
-- The files in the bucket claim-documents, newest first: the bucket's listing as a table (DuckDB), not the
-- files' contents. smarty-document-provider stores them as <claim>/<document id>/<file name>.
select split_part(key, '/', 1) as claim, split_part(key, '/', 3) as file,
       round(size / 1024, 1) as kb, last_modified
from docs
order by last_modified desc
limit 50
