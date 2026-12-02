-- @database smarty
-- The claims of one policy, newest first.
select c.claim_number, c.status, c.loss_date, c.estimated_amount, c.created_at
from claims.claims c
join claims.policies p on p.id = c.policy_id
where p.policy_number = 'POL-0000001'
order by c.created_at desc
