# Database schema

Room database `linkspace.db`, version **5** (Milestone 6 changed no table, so the version is still 5). The exported schema JSON for each version is in `app/schemas/`. The database is in the app's private storage and is not backed up by Android (see `PRIVACY.md`).

## Tables

### saved_items (`SavedItemEntity`)
`id` (PK, UUID text), `type` (`LINK ARTICLE YOUTUBE SOCIAL IMAGE PDF FILE NOTE`), `title`, `url`, `normalizedUrl` (duplicate key), `domain`, `description`, `content` (note text), `siteName`, `thumbnailUri` (web address), `localUri` (path of an imported file **relative to the app files folder**, e.g. `items/<id>/name.pdf`), `mimeType`, `metadataStatus`, `metadataAttempts`, `isFavorite`, `isArchived`, `isInbox`, `lastOpenedAt`, `createdAt`, `updatedAt`, `deletedAt` (set while the item is in the Trash, see below), `readStatus` (`UNREAD READING DONE`, default `UNREAD`, local only), `queuedAt` (when the user added the item to Up next, null if not queued, local only).
Indexes: createdAt, isFavorite, isInbox, lastOpenedAt, deletedAt, url, normalizedUrl, metadataStatus, updatedAt, domain, type, isArchived.

### collections
`id`, `name`, `description`, `colorHex`, `iconName`, `coverPath` (relative, `covers/<id>/...`), `sortOrder`, `createdAt`, `updatedAt`, `deletedAt`.

### item_collection
`(itemId, collectionId)` PK, `addedAt`. Both columns are foreign keys with `ON DELETE CASCADE`.

### tags
`id`, `name`, `normalizedName` (unique, lower-cased), `createdAt`.

### item_tag
`(itemId, tagId)` PK. Foreign keys with `ON DELETE CASCADE`.

### reminders
`id`, `itemId` (FK, cascade), `remindAt`, `isDone`, `notifiedAt`, `createdAt`, `updatedAt`.

### sync_operations and sync_meta (Milestone 5)
`sync_operations(entityType, entityId, operation, attempts, createdAt, lastError)` is the outbox filled by triggers while signed in. `sync_meta(key, value)` holds sync progress and the enabled flag. Neither holds tokens or passwords. Both are cleared on sign-out.

## Triggers
`SyncSchema` installs `sync_*` triggers on every open. They write to `sync_operations` only while `sync_meta.enabled = 1`. Import and "Delete local library" rely on them: while signed in, imported records are uploaded and a library deletion is sent to the cloud as deletions.

## Where the data lives on the device
| kind | place | cleared by |
|---|---|---|
| Records | `databases/linkspace.db` (+ `-wal`, `-shm`) | Delete local library |
| Original files | `files/items/<itemId>/`, `files/covers/<collectionId>/` | Delete local library (also removed one by one when an item or collection is deleted) |
| Thumbnails | `cache/thumbnails/` (the image loader's disk cache, 100 MB cap) | Clear cached thumbnails |
| Temporary files | the rest of `cache/` | Clear temporary files |
| Settings | `files/datastore/user_preferences.preferences_pb` | kept by every action above |

Data management shows these four sizes separately. Clearing thumbnails or temporary files never touches records or original files.

## Backup file mapping
See `IMPORT_EXPORT_FORMAT.md`. Not exported: `localUri`, `coverPath`, `metadataAttempts`, `deletedAt` rows, `normalizedUrl` and `domain` (derived again on import), `notifiedAt`, sync tables, settings.

## Trash
An item with `deletedAt` set is in the Trash. Its row, files, `item_collection`, `item_tag` and `reminders` rows are kept. It is hidden from every list, count, search and export. It is deleted for good (row, files, reminders, then unused tags) 30 days after `deletedAt`, or when the user empties the Trash or deletes it there. Collections still use `deletedAt` as a tombstone; only items use it as a Trash.

## Migrations
`MIGRATION_1_2` to `MIGRATION_5_6` in `Migrations.kt`. Room validates the schema against `app/schemas/6.json`. Version 6 adds `saved_items.readStatus TEXT NOT NULL DEFAULT 'UNREAD'` and `saved_items.queuedAt INTEGER`; existing rows become unread and not queued.
