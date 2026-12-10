# Link Space backup format

Used by Profile, Data management, Export library (JSON) and Import backup. Code: `data/backup/` (`BackupFormat`, `BackupParser`, `BackupRepository`, `BackupExport`).

## What a backup is

A single UTF-8 JSON file. It holds the library's **records and relationships**. It does **not** hold the bytes of imported images and PDFs, and it holds no account data, tokens, keys or settings.

```json
{
  "format": "linkspace-backup",
  "schemaVersion": 1,
  "exportedAt": 1796800000000,
  "exportedAtIso": "2026-12-09T08:26:40Z",
  "appVersion": "1.0",
  "items":           [ ... ],
  "collections":     [ ... ],
  "tags":            [ ... ],
  "itemCollections": [ ... ],
  "itemTags":        [ ... ],
  "reminders":       [ ... ],
  "counts": { "items": 0, "collections": 0, "tags": 0, "itemCollections": 0, "itemTags": 0, "reminders": 0 }
}
```

`counts` is written last and holds what the exporter really wrote. The importer compares it with the arrays, so a file that was cut off or edited is refused as incomplete.

### items
| field | type | notes |
|---|---|---|
| `id` | string | stable id, `[A-Za-z0-9_-]{1,64}`, required |
| `type` | string | `LINK ARTICLE YOUTUBE SOCIAL IMAGE PDF FILE NOTE`, required |
| `title` | string | up to 500 characters; a missing title becomes the site name or "Untitled" |
| `url` | string | http or https only; required for LINK, ARTICLE, YOUTUBE, SOCIAL |
| `description` | string | up to 5,000 |
| `note` | string | the user's note, up to 100,000 |
| `siteName`, `thumbnailUrl`, `mimeType` | string | thumbnail must be http(s); mime must look like `type/subtype` |
| `attachmentName` | string | display name only (bare file name). Never used as a path |
| `metadataStatus` | string | `NONE PENDING ...`; unknown value becomes `NONE` |
| `favorite`, `archived`, `inbox` | boolean | defaults: false, false, true |
| `lastOpenedAt`, `createdAt`, `updatedAt` | number (ms since epoch) | 0 to year 2100; `updatedAt` defaults to `createdAt` |
| `readStatus` | string | `UNREAD READING DONE` (any case). Optional, added in app 0.2; missing means `UNREAD`, an unknown value becomes `UNREAD` and is counted as adjusted |
| `queuedAt` | number (ms since epoch) | optional; the time the item was added to Up next |

### collections
`id`, `name` (required), `description`, `color` (`#RRGGBB` or `#RRGGBBAA`), `icon` (letters, digits, `_`), `sortOrder`, `createdAt`, `updatedAt`. Cover images are not exported.

### tags
`id`, `name` (required), `createdAt`. Tags are unique by lower-cased name.

### itemCollections, itemTags
`{ "itemId", "collectionId", "addedAt" }` and `{ "itemId", "tagId" }`. Only links between exported records are written.

### reminders
`{ "id", "itemId", "remindAt", "done", "createdAt" }`.

## Rules
- Valid UTF-8 (a lone surrogate in app text is written as `?`). A UTF-8 byte order mark is accepted when reading.
- Unknown fields are allowed. The importer **lists** them in the preview and does not import their values.
- Archived items and items in the inbox are exported. Deleted items are not.

## CSV export
Columns: `id,type,title,url,domain,site,description,note,favorite,archived,in_inbox,collections,tags,saved_at,updated_at,last_opened_at,reminder_at,attachment_name,reading_status`.
UTF-8 with a byte order mark (so Excel reads it as UTF-8), CRLF rows, RFC 4180 quoting (commas, quotes and line breaks inside quoted cells, quotes doubled). Dates are ISO 8601 UTC. Collections and tags are joined with `; `. A text cell that starts with `=`, `+`, `-`, `@`, a tab or a carriage return gets a leading `'` so a spreadsheet does not run it as a formula. CSV is a one-way export; Import reads JSON only.

## Import rules
1. **Read.** At most 25 MB, read fully into memory, strict UTF-8, JSON nesting at most 24 levels, at most 100,000 items, 5,000 collections, 20,000 tags, 500,000 relations. Anything else is refused with a reason.
2. **Check.** `format` must be `linkspace-backup`. `schemaVersion`: newer than the app is refused ("update the app"); older is upgraded step by step (below); missing or not a whole number is refused.
3. **Validate every record.** A bad record is skipped and counted with its reason (shown in the preview). Bad optional values are cleared or shortened and counted ("adjusted"). Relations that point to a record that is not in the file are counted and skipped.
4. **Preview.** Nothing is written. The user sees how many items, collections, tags, memberships and reminders will be added and how many items are skipped as duplicates.
5. **Confirm, then write once.** All inserts happen in one database transaction. An interrupted import leaves the library as it was.

### Duplicates and ids
- An item is a duplicate (skipped, never overwritten) when its id is already a live item, or its normalized link equals a live item's, or (for items without a link) type, title, text and created time are equal.
- The id is kept. If a deleted record still owns the id, the new item gets a fresh id.
- A collection with the same id or the same name (ignoring case) is "already here": it is reused. A tag with the same name (ignoring case) is reused.
- Collection and tag memberships are added only for items that were added now. A skipped item keeps exactly what it had.
- Imported collections go to the end of the collection order.

### Reminders
Only open reminders in the future, for items that were added, are imported. Done or past ones are skipped and counted, because a past reminder would fire as soon as the import ends.

### Files
Backups hold no file bytes. An image or PDF item is added **without its file** (the preview says how many). The original file on the old device is not touched. To move files, move the files themselves.

### Sync
Imported records go through the normal database triggers: while signed in they are queued and uploaded like any new item; as a guest nothing is queued.

## Versions and upgrades
`BackupMigrations.steps` maps "version N" to a function that turns a version N file into version N+1. `BackupParser` runs the steps in order until the file is current. A missing step means "unsupported" (refused, never guessed). A step must keep every field it does not understand; fields the current version does not know are reported, never silently dropped.

Schema 1 is the first version, so the map is empty. When schema 2 exists, add `1 to { json -> ... }` and a test next to `an older backup is upgraded step by step`. Never change what an existing version means.

## Trash and exports
Items in the Trash are not exported. A backup never contains trashed items, so importing one cannot bring them back. If an imported item has the id of a trashed item it is added under a new id (the trashed copy keeps its id until it is deleted for good).
