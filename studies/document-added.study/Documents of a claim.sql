-- @database smarty
-- The documents of one claim, newest first. Change the claim number.
select id, document_type, file_name, content_type, size_bytes, status, uploaded_by, object_key, created_at
from document_provider.documents
where claim_number = 'CL-2026-112079'
order by created_at desc
