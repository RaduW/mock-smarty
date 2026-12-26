# The study format

A study is a directory. Vivarium lists the studies directory on every request, so a study written there
shows up in Vivarium's Studies panel at once, without a restart.

## Where

```
~/.vivarium/studies/                      the studies directory (Vivarium's `studies.directory`)
├── claim-created.study/                  the study "claim-created"
│   ├── layout.json                       the document (required)
│   ├── Claim created.story.md            files of the study, side by side
│   ├── Claims.http
│   ├── Open claims.sql
│   └── files/                            attachments: files of any kind for requests to send
│       └── upload/invoice.pdf            (the attachment "upload/invoice.pdf")
└── mr-1234/                              a folder: plain directory, no extension
    └── claim-status.study/               the study "mr-1234/claim-status"
        └── …
```

- The directory may be configured elsewhere: `VIVARIUM_STUDIES__DIRECTORY`, or `studies.directory` in the
  `vivarium.yaml` the user runs Vivarium with. Default `~/.vivarium/studies`. Ask if unsure.
- **Folders** group studies: study `mr-1234/claim-status` is `mr-1234/claim-status.study/`. A study can't be
  inside another study (no `.study` directory above it).
- **Never overwrite** an existing study the user didn't ask you to replace: pick another name, or ask.

## Names

- **A study name** is one or more parts separated by `/` (folders, then the study). At most 10 parts and
  255 characters.
- **Each part:** 1–64 characters of letters, digits, spaces, `_` and `-`. It starts with a letter or digit,
  doesn't end with a space, and has **no dots**. Valid: `MR 1234 claim status`, `feature-x/happy-path`.
  Invalid: `v1.2`, `-draft`, `notes.`.
- **A file name:** a plain name (no `/ \ : * ? " < > |`, no control characters), not starting with a dot or
  space, at most 120 characters before the extension, ending in one of the extensions below. `layout.json` is
  reserved.

## Files

| Extension | Kind | Opens as | Reference |
|---|---|---|---|
| `.story.md` | story | a story: text with runnable steps | [story.md](story.md) |
| `.md` | note | a markdown note | (plain markdown; ```` ```mermaid ```` blocks are drawn as diagrams) |
| `.http` | request file | an editor sending HTTP requests | [http-files.md](http-files.md) |
| `.kafka` | Kafka file | an editor sending Kafka messages | [kafka-files.md](kafka-files.md) |
| `.sql` | query | a query: its SQL, or its result as a table | [queries.md](queries.md) |
| `.json` | saved event | an event's content (an event added to the study) | [events-and-filters.md](events-and-filters.md) |
| `http-client.env.json` | environments | the request files' environments (exact name) | [http-files.md](http-files.md) |

- Files are UTF-8 text. Other extensions are not part of the study: Vivarium ignores them, and drops them
  the next time the user saves the study.
- `http-client.env.json` is shared by all request files, Kafka files and stories of the study.
- Saved events (`.json`) are copies of real events: don't invent them. A study made by this skill normally
  has none.

## Attachments: `files/`

Files of any kind (PDFs, images, JSON fixtures) that requests send: a request's body names one with a line
`< name` (see [http-files.md](http-files.md)). They're in the study's `files/` directory, optionally in
subdirectories; an attachment's name is its path there: `files/upload/invoice.pdf` is `upload/invoice.pdf`.

- Write them as plain files into `files/` (copy them; binary is fine). Vivarium lists them under the study,
  and the user can add more there.
- Names: 1–5 parts separated by `/`, each a plain file name (no `\ : * ? " < > |`, not starting with a dot or
  a space), at most 128 characters each, 255 in all. At most 20 MiB per file (Vivarium's default).
- They aren't part of the study's document: saving the study in Vivarium keeps them; renaming or moving it
  takes them along.
- **Only real files:** a fixture from the tests or the repository, or a file the user gives. Don't invent
  binary content. If a request needs a file you don't have, say so in the story and leave the `< name` for
  the user to attach (the checker warns about it).

## layout.json

The study's document without its files. A study written by a tool has **no `layout`** (that's dockview's
internal format, only Vivarium writes it). Vivarium then opens the study with its default layout (Events in
the middle, Studies and Resources on the left) plus the files listed in `open`:

```json
{
  "version": 1,
  "open": ["Claim created.story.md", "Open claims.sql"]
}
```

- `version`: always `1`.
- `open`: the files to open as panels, in order; the first is shown. Names must match files of the study
  exactly (others are skipped). Without `open`, Vivarium opens the study's stories (or, without stories, its
  notes).
- Keep `open` short: the story, and maybe one query or request file. The others are reachable in the Studies
  panel.
- When the user saves the study in Vivarium, `layout.json` gets a full layout instead; that's expected.

## Writing a study

1. Choose a name (folder optional): short, descriptive, valid (above). Check `<studies>/<name>.study` doesn't
   exist.
2. Create the directory, write the files, then `layout.json`.
3. Run `scripts/check_study.py <study directory>`; fix what it reports.
4. Tell the user the study's name. In Vivarium's Studies panel, the refresh button (↻) lists it (or reloading
   the page); clicking it loads it.

## Templates

Templates are canned request files, Kafka files and queries the team shares, offered in every study (the
Studies panel's Templates section). They aren't studies:

- **Where:** the directory `TEMPLATES` in the **project studies** directory (`studies.project_directory`, often a
  team's checkout), in folders as you like: `TEMPLATES/claims/Create claim.http`. Not in the user's own
  studies directory.
- **What:** single `.http`, `.kafka` or `.sql` files, written as in a study (same syntax and file names; see
  [http-files.md](http-files.md), [kafka-files.md](kafka-files.md), [queries.md](queries.md)). Other files are
  ignored. No `layout.json`, no environments file.
- **Variables:** a template has no environment of its own; its `{{…}}` are filled in from the study it is
  opened in. Prefer names any study has: `{{service.<source>}}` for base URLs when Mycelium proxies the
  service, and variables the file defines itself (`@claimId = …`) for the rest.
- Write templates only when asked to; a study is the usual deliverable.
