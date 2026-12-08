-- @bucket docs = mock-smarty/claim-documents/CL-2026-112001/
-- The files of one claim in the bucket (<claim>/<document id>/<file name>), newest first. Change the claim
-- number in the line above.
select split_part(key, '/', 2) as document_id, split_part(key, '/', 3) as file_name, size, last_modified
from docs
order by last_modified desc
