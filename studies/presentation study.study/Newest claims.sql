-- @database smarty
-- The newest claims with their policy and client: a query over mock-smarty's PostgreSQL, read-only.
select c.claim_number, c.status, c.loss_date, c.estimated_amount,
       p.policy_number, cl.first_name || ' ' || cl.last_name as client
from claims.claims c
join claims.policies p on p.id = c.policy_id
join claims.clients cl on cl.id = p.client_id
order by c.created_at desc
limit 20
