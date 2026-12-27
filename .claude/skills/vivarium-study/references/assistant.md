# Helping in Vivarium: changing what the window shows, and the file being looked at

The user works in Vivarium and asks for a change to what they see, e.g. "add a filter that shows DB events
for table claim", "hide the log lines in the story's second events block", "add a column with the status",
"make this query also return the status", "add a request that approves the claim". You make the change **in
files**, and Vivarium shows it at once.

Two kinds of requests:
- **The file the user is looking at** (a query, a request or Kafka file, a story, a note): the next section.
- **An event view** (an Events panel's filters, view and columns, or a story's events block): sections 1 to 4.

## The window on disk

Vivarium keeps its current window on disk, whatever is open: a personal study, a read-only project study,
or no study at all.

```
$VIVARIUM_WINDOW                       default ~/.vivarium/window
├── window.json                        what is on screen (read it first)
└── current.study/                     the window's panels and files, in the format of a study directory
    ├── layout.json                    the layout: every open panel with its settings (params)
    └── Claim created.story.md, …      the window's files: stories, .http, .kafka, .sql, notes
```

`window.json`:

```json
{
  "study": {"kind": "personal", "name": "claims/mr-1234"},
  "lastPanel": {"id": "events", "title": "Events", "kind": "events"},
  "unsaved": false,
  "savedAt": "2026-12-27T07:24:39Z"
}
```

- `study` is `null` when no study is loaded.
- `lastPanel` is the panel the user worked in last (not the terminal). It's a hint, not the answer.

**Edit only `current.study/`**, never the studies directory (`~/.vivarium/studies`) or a project's checkout.
Vivarium takes the change in like one made by the user:
- a personal study saves it itself;
- a project study, or no study, shows it as unsaved.

`$VIVARIUM_WINDOW` and `$VIVARIUM_URL` are set in Vivarium's AI Assistant panel. Elsewhere, use the defaults:
`~/.vivarium/window` and `http://127.0.0.1:8090`.

## The file the user is looking at

"This query", "this file", "here", or a request that only fits one kind of file means the file of the panel the
user worked in last:

1. `lastPanel.id` in `window.json` → that panel in `layout.json` (`layout.panels[<id>]`) → its `params.file`, the
   file's name in `current.study/`.
2. The panel's `contentComponent` says what it is, and which reference has the format:

   | `contentComponent` | File | Format |
   |---|---|---|
   | `query` | `.sql` | [queries.md](queries.md) |
   | `requests` | `.http` (also `http-client.env.json`, the environments) | [http-files.md](http-files.md) |
   | `kafka` | `.kafka` | [kafka-files.md](kafka-files.md) |
   | `story` | `.story.md` | [story.md](story.md) and the reference of each block |
   | `notes` | `.md` | plain markdown (```` ```mermaid ```` blocks are drawn) |
   | `events` | (none: an event view) | sections 1 to 4 below |

3. **When it isn't clear:** `lastPanel` has no `file` (e.g. the Studies panel), the request names another kind of
   file than `lastPanel`'s ("this query" while `lastPanel` is a story), or several open panels would fit. Then ask
   with **AskUserQuestion**, one option per open panel that has a fitting file, by its `title` (and file name).
4. **Edit that file only,** in place, keeping what the request doesn't touch: the other requests of a `.http` file,
   the `-- @database` and other `--` directives of a `.sql` file, `{{variables}}`, a story's other sections and
   its fence lines (with `height=`). A new file only when asked ("add a query file for …"): it appears in the
   study, but opens in a panel only when the user opens it from the Studies panel.
5. **A story or note in edit mode** keeps what its editor holds: Vivarium shows your change once the user is
   back in read mode. Say so when you change a story or note.

Then check (section 4: `check_study.py` covers stories, request, Kafka and query files) and tell the user what
you changed.

## 1. Find the event views

An **event view** is one of two things:
- an **Events panel**: in `layout.json`, an entry of `layout.panels` with `"contentComponent": "events"`,
  named by its `title`;
- an **events block of an open story**: a `"contentComponent": "story"` panel's `params.file` names the
  `.story.md`. Each ```` ```events ```` block in it is a view, named by the headings above it (the nearest
  `##`, and the `#` above that, if any).

```json
{
  "version": 1,
  "layout": {
    "panels": {
      "events": {
        "id": "events", "contentComponent": "events", "title": "Events",
        "params": {
          "filterRules": [{"id": "a1", "action": "hide", "expression": "$.type == \"log\"", "enabled": true}],
          "filterFallback": "show",
          "view": "table",
          "columns": [{"name": "Status", "path": "$.status"}]
        }
      },
      "story:85a9…": {"id": "story:85a9…", "contentComponent": "story", "title": "Claim workflow",
                      "params": {"file": "Claim workflow.story.md"}}
    },
    "grid": {"…": "dockview's arrangement: leave it alone"}
  }
}
```

## 2. Choose the target, or ask

- **The user named it** ("the DB events panel", "the story's first section"): use it.
- **There's exactly one event view:** use it, and say which.
- **There are several, and the request doesn't say:** ask with **AskUserQuestion**, one option per view,
  labelled so the user recognises it:
  - `Events (panel)`, `DB events (panel)`;
  - `Claim workflow · ## 1. Create a claim`, `Claim workflow · ## 2. Approve it`.

  Put the one matching `lastPanel` first and say it's the one they worked in last. Don't guess: a wrong edit
  in a story is worse than one question.

Ask also when the change itself is unclear, e.g. "show DB events for table x" when x could be `claim` or
`claim_history`. Look at real events first (below), then ask with the names you found.

## 3. Make the change

### An Events panel: its params in `layout.json`

| Param | Meaning | Default when absent |
|---|---|---|
| `filterRules` | the rules in order, `{id, action: "show"\|"hide", expression, enabled}`; the first enabled rule that matches decides | `[]` |
| `filterFallback` | what happens to events no rule matches: `"show"` or `"hide"` | `"show"` |
| `view` | `"all"` (the list), `"first"` (only the first event, a field per line) or `"table"` | `"all"` |
| `columns` | the table's columns, `{name, path}` (`path`: a JSONPath into the event) | `[]` |

- Give a new rule a new unique `id`, any short string.
- Change only the params you need. Leave `grid` and the other panels alone.
- "Show only X" usually means a `show` rule for X plus `"filterFallback": "hide"`, and keeping the
  existing rules unless they contradict it. Say what you kept.

### A story's events block: its lines in the `.story.md`

Change the lines between the fences, in the events-block syntax of
[events-and-filters.md](events-and-filters.md) (`show:`, `hide:`, `# show:` for a rule switched off,
`else:`, `view:`, `column:`):
- keep the fence line as it is, including `height=` (e.g. ```` ```events height=480 ````);
- keep `{{variables}}`, which the story fills in;
- change nothing else in the story unless asked.

### The filter expressions

[events-and-filters.md](events-and-filters.md) has the expression language and the fields of each event
type, e.g. `$.type == "db" and $.table == "claim"`.

## 4. Check

- **Look at real events** before writing a filter on names you haven't seen (tables, topics, sources,
  loggers). The list is a stream, so read it for a moment:

  ```sh
  curl -sN --max-time 2 "$VIVARIUM_URL/api/events" | sed -n 's/^data: //p' | jq -c 'select(.type == "db") | {source, schema, table}' | sort -u
  ```

- **Check the result:** `python3 <this skill>/scripts/check_study.py "$VIVARIUM_WINDOW/current.study"`
  checks story blocks and expressions. It reports problems with the window's other files too; only yours
  matter here.
- **Tell the user** what you changed and where, in one or two lines. They see the result in Vivarium at
  once. `window.json` says `"unsaved": true` for a few seconds after your edit, until a personal study has
  saved it by itself. That's expected: don't report it.
