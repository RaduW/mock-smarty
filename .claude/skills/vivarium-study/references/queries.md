# Queries (`.sql` files and ```sql blocks)

A query is one piece of SQL with one table as its result. In Vivarium it shows the SQL in edit mode and its
result in run mode. The same text is a `.sql` file of the study or a ```sql block in a story.

## The target: directive comments

The first lines say what the SQL runs on. They are SQL comments, so the text stays valid SQL.

```sql
-- @database smarty
select claim_number, status, created_at
from claims.claims
where status = 'OPEN'
order by created_at desc
```

```sql
-- @bucket docs = mock-smarty/claim-documents/CL-2026-112065/
select key, size, last_modified
from docs
order by last_modified desc
```

- `-- @database <name>`: the SQL runs on that PostgreSQL database. `<name>` is a database **as configured in
  Vivarium** (its `resources.databases`), not the PostgreSQL database name. See
  [environment.md](environment.md) for how to find the names.
- `-- @bucket <table> = <store>/<bucket>[/<prefix>]`: the bucket's object listing becomes the table
  `<table>`. `<store>` and `<bucket>` are as configured in Vivarium (`resources.s3_stores`,
  `resources.buckets`). The optional prefix (a "directory") is sent to S3; it includes subdirectories.
  Several `@bucket` lines are allowed (each its own table name: letters, digits, `_`, not starting with a
  digit); they can be joined.
- A query has **either** one `@database` **or** `@bucket` lines, never both. Without a target it fails.
- `-- @view first` shows the result as **one row**, a column per line, instead of a table. Use it whenever the
  query is meant to return a single row: one claim by its number, a count, a summary. If the query returns
  more rows after all, Vivarium shows the first with a warning sign (⚠ first of N rows), and the user can
  switch to All. `-- @view all` (the default) shows the table.
- Other comment lines are fine anywhere. A misspelt directive (`-- @databse`) is an error.

## On a database (PostgreSQL)

- **Read-only:** a read-only transaction on a read-only connection. `INSERT`, `UPDATE`, `DELETE` and every
  `CREATE` (temporary tables too) fail. Use CTEs (`with … as (…)`) instead of temporary tables.
- **PostgreSQL's own SQL:** casts (`::date`), JSON operators (`payload->>'status'`), `ilike`, window
  functions, `generate_series`, all fine.
- Names: schema-qualify tables (`claims.claims`); quote mixed-case identifiers (`"Mixed Case"`).
- **Several statements** are allowed; the table shows the last one that returns rows (a `set` before it only
  prepares).
- Timeout 30 s; at most 10,000 rows returned (a badge says when there were more). Both configurable in
  Vivarium.

## On buckets (DuckDB)

Each import lists the bucket (or the prefix) when the query runs, so the result is always current, and loads
the listing into an in-memory DuckDB.

| Column | Type | |
|---|---|---|
| `key` | VARCHAR | the object's full key, e.g. `CL-2026-112065/0aeb…/invoice.pdf` |
| `size` | BIGINT | bytes |
| `last_modified` | TIMESTAMP WITH TIME ZONE | |
| `etag` | VARCHAR | |
| `storage_class` | VARCHAR | |

- No content type, and **no object contents**: only the listing.
- **DuckDB's SQL**, not PostgreSQL's: `split_part(key, '/', 1)`, `regexp_extract`, `strftime`, `like`,
  `ilike`; `string_split` and list functions.
- Only directly in a directory: `where key not like 'claims/112005/%/%'`.
- Files and network are off inside the query, and settings can't be changed (`set …` fails).
  `create table … as select …` works (in the query's own memory) for preparing.
- At most 100,000 objects per import (a warning says when there were more).

## In stories

A ```sql block is a query in the story: read mode shows its result, Edit shows its SQL.

````markdown
```sql
-- @database smarty
-- @view first
select id, claim_number, status, updated_at
from claims.claims
where claim_number = '{{claim}}'
```
````

- `{{name}}` is filled in from the story's context before the query runs: variables, environment values and
  stored values of the story's requests (see [http-files.md](http-files.md)). That's how a query shows the
  row a previous step created: store the claim number from the answer (`> @claim = $.claimNumber`), then
  query it.
- A story shows 10 rows per page; keep results small (`where`, `limit`).

## Good queries for studies

- Show **state**: the rows a step changed, the objects a step stored. Filter on what the story's requests
  created (`{{claim}}`), so the result is about this run, not the whole table.
- **One row expected** (filtered by a unique value, `limit 1`, an aggregate without `group by`): add
  `-- @view first`, so it reads as a record, not as a one-line table.
- Order newest first (`order by created_at desc`, `order by id desc`) when looking at what just happened.
- One question per query; name the `.sql` file after the question ("Open claims of a client.sql").
- Only use tables and columns you have seen: in the application's migrations or entities, or in Vivarium's
  Resources listing. A wrong column fails with PostgreSQL's message, pointing at it.
