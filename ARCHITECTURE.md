# LinkSpace Architecture

Single Gradle module `:app`. Package root `com.linkspace.app`. MVVM, unidirectional data flow.

```
UI (Compose screen)  ->  ViewModel (StateFlow<UiState>)  ->  Repository  ->  DAO / DataStore
```

Rules:
- Room is the source of truth. Screens never touch DAOs or DataStore.
- ViewModels expose immutable state through `StateFlow`. Screens read it with `collectAsStateWithLifecycle`.
- Dependencies point one way: `feature` -> `data` -> `domain`. `core` has no feature code. `domain` has no Android code.
- Hilt wires everything. IDs are UUID strings made on the device.

## Packages

```
core/
  designsystem/theme       Color, Type, Shape, Spacing, Theme (+ extra colours)
  designsystem/components  LsPrimaryButton, LsSecondaryButton, LsCard, LsSearchBar,
                           LsEmptyState, LsLoadingState, LsErrorState, screen scaffolds
  navigation               Routes, TopLevelDestination, LinkSpaceNavHost + bottom bar
  ui                       LibraryUiState, CountStateViewModel (loading/empty/content/error + retry)
  util                     newId(), nowMillis()
data/
  local/entity             7 Room entities
  local/dao                5 DAOs
  local                    LinkSpaceDatabase, Converters
  preferences              UserPreferencesRepository (DataStore)
  repository               Library, Save, Item, Collection repositories, TagResolver
di/                        DatabaseModule, DataStoreModule
domain/model               ItemType, SyncOperationType, ThemeMode, ViewMode, UserPreferences
feature/                   onboarding, home, inbox, browser, detail, add, collections, library (shared UI), share, revisit, profile
```

## Data model

- `saved_items` holds every item. `type` is LINK, ARTICLE, YOUTUBE, SOCIAL, IMAGE, PDF, FILE or NOTE. `isInbox` is true until the item is sorted. `deletedAt` is a soft delete so a later sync can send it.
- `collections` and `saved_items` are many-to-many through `item_collection` (composite PK, both FKs cascade, index on `collectionId`).
- `tags` and `saved_items` are many-to-many through `item_tag`. `tags.normalizedName` is unique.
- `reminders` belong to one item (cascade delete).
- `sync_operations` is an outbox for a future cloud sync. Unused in Milestone 1.
- Enums are stored by name. Converters decode unknown values to a safe default, so a bad row never crashes a read.
- Schema JSON is exported to `app/schemas/` for migration tests. Keep it in version control.
- Foreign keys: Room enables `PRAGMA foreign_keys` itself.

## State handling

- Start: `MainViewModel` holds `UserPreferences?`. `null` means still loading, so the activity draws nothing and no wrong screen flashes. Start route is chosen once.
- Count screens (Home, Inbox, Collections) share `CountStateViewModel`: Loading, Empty, Content, Error, with `retry()`.
- Theme: `LinkSpaceTheme(themeMode)`. Dark is default. System bar icon colours follow the app theme.

## Save engine (Milestone 2)

```
Share Sheet -> ShareActivity -> ShareViewModel -> SaveRepository -> Room
                                      |-> FileImporter (copy to files/items/<id>/)
                                      |-> MetadataFetcher (OkHttp, guarded)
                                      '-> MetadataScheduler -> MetadataWorker -> MetadataRepository
```

- `ShareActivity` has its own task (`taskAffinity=""`, excluded from recents), so closing it returns to the app the user shared from. It must copy files before it closes, because the sender's URI permission ends with it.
- Save order: the item is written to Room first. Page details never block it. If details have arrived they are stored (`metadataStatus` DONE). Otherwise the item is stored as PENDING and a WorkManager job (network required) fills it in later. The job only changes a title that is still the domain or URL, and only fills empty description, site and thumbnail, so user edits stay.
- Duplicates: `normalizedUrl` is a dedupe key (no scheme, no `www.`, no tracking params, sorted query, YouTube ids unified). "Update" adds collections and tags, only switches favorite on, and appends a different note. Nothing is removed.
- Network safety (`data/network`): one `OkHttpClient` for the whole app (also used by Coil). `GuardedDns` drops non-public addresses at connect time, so a DNS answer cannot be swapped after the check. A network interceptor enforces HTTPS, port 443 and the host rules on every hop. Redirects are followed by hand, at most 5. HTML is read up to 512 KB and parsed as text only.
- Files: only `content://` URIs; our own FileProvider authority is refused; PDFs need a `%PDF-` header and images must decode; names are sanitized; 100 MB cap. A failed database write deletes the copied files.
- Imported file paths are stored relative to `filesDir` in `saved_items.localUri`.
- Room v2 adds `normalizedUrl`, `domain`, `description`, `metadataStatus`, `metadataAttempts` (`Migrations.MIGRATION_1_2`).

## Personal library (Milestone 3)

Flow: Compose screen, ViewModel (StateFlow), repository, DAO. Screens never touch Room.

- `LibraryScope` (All, Favorites, Recent, Unorganized, Archived, Collection(id)) picks the slice. Its `key` is the navigation argument (`browse/{scope}`). `isInbox` is no longer used for queries: the Inbox screen is scope All.
- `LibraryRepository.observeLibrary(scope)` combines items, tag links and collection links into `LibraryItem(item, tags, collections)`. `observeItem` adds reminders. `observeSmartCounts` feeds the Collections screen.
- `LibraryQuery` (pure Kotlin) filters, searches and sorts the list in memory. `ContentFilter` and `SortOrder` live beside it.
- Writes: `ItemRepository` (favorite, archive, title, note, collections, tags, delete), `CollectionRepository` (create, update, delete, cover import), `SaveRepository` (new items, shared with the Share flow). Multi-row writes run in one transaction and in chunks of 500 ids.
- `BrowserViewModel` serves every list screen. `ItemDetailViewModel` and `AddItemViewModel` serve the other two.
- Collections: `item_collection` is the only link. Deleting a collection removes join rows only (FK cascade on the join, never on `saved_items`).
- Delete is hard. The item row goes, its tag and collection links cascade, and `FileImporter.deleteFolderOf` removes the private file folder (it refuses any path outside `files/items` and `files/covers`). Tags left with no item are removed.
- Files: imported into `files/items/<id>/`, covers into `files/covers/<id>/`. Paths are stored relative. FileProvider (`files-path items/`) is used only to open and share.
- Item type ARTICLE is set when a page reports `og:type=article`. Older rows keep LINK. Filter "Links" = LINK + SOCIAL.
- Database version 3. `MIGRATION_2_3` adds `collections.coverPath`. Schema JSON for v3 is in `app/schemas/`.

### Device tests
`app/src/androidTest` runs repositories on an in-memory database (`LibraryRepositoryTest`). The Gradle run uninstalls the app, which deletes its data. To keep data, copy it out first and put it back after reinstalling:
```
adb exec-out "run-as com.linkspace.app tar cf - databases files" > backup.tar
adb push backup.tar /data/local/tmp/ls_bk.tar
adb shell "run-as com.linkspace.app tar xf /data/local/tmp/ls_bk.tar"
```

## Search and rediscovery (Milestone 4)

Flow is the same: Compose screen, ViewModel, repository, DAO. Search, Revisit and Settings never touch Room directly.

- **Search.** `SearchSql` (pure Kotlin, `data/local/search`) builds one SQL string from a `SearchRequest` (query, `SearchFilters`, `SortOrder`, `limit`). Values are always bound as arguments. Every search word must match one of: title, URL, domain, site, description, note, a tag name or a collection name. Filters combine with AND: content type, collection, tags (all must match), favorite, archive (hide, include, only), date saved, source domain. `SavedItemDao.search` is a `@RawQuery` that observes the five tables it reads, so results refresh when data changes. `SearchRepository` wraps it. `SearchViewModel` debounces typing by 200 ms and keeps the query in `SavedStateHandle`, so it survives process death and navigating away.
- **Paging.** The result list is a growing `LIMIT` window (60, then +60 near the end of the list, capped at 900, under SQLite's 999 bind limit). The full library is never loaded. A separate `COUNT(*)` gives the result count.
- **Indexes.** v4 adds `updatedAt`, `domain`, `type`, `isArchived` to the existing ones. `LIKE '%word%'` cannot use an index, so there is no index for text; the structured filters narrow rows first. There is no FTS table. Fine for tens of thousands of items.
- **Recent searches.** Not stored, by decision: a list of what you searched for is private data with little value. Suggestions come from your own tags, collections and sources instead.
- **Recently opened.** `ItemRepository.markOpened` writes `lastOpenedAt` through a conditional UPDATE (`lastOpenedAt IS NULL OR lastOpenedAt < now - 60 s`), so repeat calls inside a minute cost no write and no recomposition. The detail page calls it once when it opens, and the Open button calls it.
- **Revisit.** `RevisitRepository.observe` combines small limited queries (10 rows each): On This Day (same month and day, earlier years, using device time zone), Forgotten saves (not archived, last activity older than N days, N from settings), Recently opened, Remind me (pending reminders), Weekly recap (counts of saved and opened items in the last 7 days, most-used collections, content types). All numbers come from Room.
- **Reminders.** One open reminder per item (setting a new time replaces the old one). `ReminderRepository` writes the row and enqueues unique WorkManager work `reminder-<id>` with an initial delay. `ReminderWorker` runs `ReminderProcessor`: skips done, already-notified or notifications-off reminders, defers to the end of quiet hours, otherwise posts and stamps `notifiedAt`. WorkManager timing is inexact: Doze can delay delivery by minutes. Exact alarms are not used (they need a special permission).
- **Digest.** One unique work `digest` runs at the next preferred time. `DigestProcessor` posts the daily nudge only when something is worth showing, and the weekly recap on Sundays only when there was activity, then plans the next run. The recap is a rolling 7 days.
- **Reboot and time changes.** `RescheduleReceiver` (BOOT_COMPLETED, MY_PACKAGE_REPLACED, TIME_SET, TIMEZONE_CHANGED) and `LinkSpaceApp.onCreate` call `ReminderRepository.rescheduleAll()`. It re-enqueues every open, un-notified reminder, so nothing fires twice.
- **Notifications.** `Notifier` is an interface (`AndroidNotifier` in production, a fake in tests). Channels: `reminders` (default importance) and `digest` (low). `POST_NOTIFICATIONS` is requested only after the user turns notifications on in settings or sets a reminder. If Android blocks them, Settings shows it and links to system settings. A tapped notification opens the item (`item_id` extra, handled in `MainActivity`).
- **Settings** (`UserPreferencesRepository`, DataStore): forgotten days (7, 14, 30, 60, 90; default 30), notifications on or off, daily nudge, weekly recap, preferred time (default 09:00), quiet hours (default 22:00 to 07:00, off). Every notification setting re-plans the digest.
- Database version 4: `reminders.notifiedAt`, four indexes (`MIGRATION_3_4`). Existing data is kept.
- Still in memory: the Browser screen (Inbox, smart and user collections) keeps its M3 in-memory search. Global Search is the paged one.

## Optional cloud sync (Milestone 5)

Guest mode is the default and needs nothing. Firebase is only used when the build has `app/google-services.json` (see `FIREBASE_SETUP.md`). Without it, `CloudModule` provides `UnavailableCloud`, no Firebase class is touched, and Profile says cloud backup is not set up.

```
Profile UI -> AccountViewModel -> SyncRepository (state machine) -> SyncEngine -> Room (SyncDao) + CloudStore / CloudFiles
                                       ^                                   ^
                              SyncWorker (WorkManager)          Firestore / Storage implementations
```

- **Room stays the source of truth.** The UI only reads Room. Nothing deletes local data because a cloud call failed. Applying cloud data to Room never needs the network.
- **Outbox by database triggers.** `SyncSchema` installs SQLite triggers (on every open, `IF NOT EXISTS`) on items, collections, tags, reminders and the two membership tables. A change writes one row into `sync_operations` (primary key: type + id, so a later change replaces the earlier one). A membership change queues its item. Triggers only fire while `sync_meta.enabled = 1` and `suppress = 0`: guests queue nothing, and cloud changes applied to Room (inside a suppressed transaction) are not sent back. This covers every write path without touching the repositories.
- **Documents** under `users/{uid}/`: `savedItems`, `collections`, `tags`, `reminders`, `profile/main`. Item documents carry the fields in the spec plus `normalizedUrl`, `isInbox`, `thumbnailUrl`, `mimeType` and attachment info. Memberships are `collectionIds` and `tagIds` inside the item. No binary data goes into Firestore.
- **Files.** A PDF or image up to 25 MB is uploaded once to `users/{uid}/items/{itemId}/attachment.<ext>` and downloaded on other devices after the item arrives. Web thumbnails are links and are not copied. Collection cover images are not synced.
- **Push.** `SyncEngine.push` drains the outbox. A transient error (no network) stops the run and WorkManager retries with exponential backoff (30 s base, up to 8 attempts per chain). A permanent error counts an attempt on that record (limit 5) and moves on; it shows as "could not sync" and "Sync now" resets it.
- **Pull.** Per type, `serverUpdatedAt > cursor` ordered by the server clock, 200 per page, cursor saved per page. Only changes since the last pull are read. Order: tags, collections, items, reminders.
- **Conflict policy** (`ConflictPolicy`, one pure rule set used by the app and the Firestore transaction): whole-record last-writer-wins on `updatedAt`; equal means same; **a deletion is final** (a tombstone beats any edit, so an old device cannot bring a deleted item back); a rejected write never overwrites, the newer cloud copy is pulled instead. Deletions are tombstones (`deletedAt`) in the cloud. Locally items are removed for real (as before) and the delete is queued. A delete queued but not yet sent also blocks a pull from re-inserting the item.
- **Tags** are unique by name: a cloud tag whose name already exists locally is aliased to the local one (`tagmap.*`).
- **Guest to Google.** `SyncRepository.run()` is a resumable state machine stored in `sync_meta.migration`: no cloud library -> `UPLOADING`; cloud library exists -> `NEEDS_DECISION` (the user sees both counts and chooses Merge or Don't connect; nothing is uploaded or downloaded before) -> `MERGING` -> `DONE`. Merge pulls with duplicate detection (same normalized link = one item, local record kept, memberships added; same collection name = one collection; the cloud twin is retired with a tombstone), then queues the whole local library (`INSERT OR IGNORE`, so a resume keeps progress), pushes, and verifies (queue empty and cloud live counts at least the local counts). Uploads are idempotent (same ids), so an interrupted run never creates duplicates. Guest data is never deleted.
- **When sync runs.** `SyncCoordinator`: at launch if signed in and the last sync is older than 15 minutes (or migration unfinished), after local edits (3 s debounce), periodically (6 h), and on "Sync now". Always with a network constraint. The library is not re-uploaded on app start.
- **Account deletion.** Profile, Delete account and cloud data: confirm, sign in again (Firebase requires a recent login), delete all Storage files, all Firestore documents, then the Firebase account. The library on this device is kept.
- **Security.** `firebase/firestore.rules` and `firebase/storage.rules`: owner-only under `users/{uid}`, typed and size-limited fields, `serverUpdatedAt` must equal the server time, attachment path must be inside the owner's folder, files max 25 MB and PDF or image only, everything else denied. The UID always comes from `request.auth`. No admin credentials in the app. App Check is installed when configured (Play Integrity in release, debug provider in debug).
- **Crash reports** are opt-in (Profile) and only when configured.
- Database v5: `sync_operations` redefined, `sync_meta` added, `reminders.updatedAt` added (`MIGRATION_4_5`).

## Data portability and privacy (Milestone 6)

```
DataManagementScreen -> DataManagementViewModel -> BackupRepository (export, preview, import)
                                                -> LocalDataRepository (usage, clear caches, delete library)
                                                -> BackupDao (export reads, import lookups and inserts, wipe)
```

- **Export** (`BackupRepository.exportTo`) streams UTF-8 JSON or CSV to an `OutputStream`: items in keyset pages of 500 (`createdAt`, `id`), then the small tables. A `counts` footer records what was written. `export(uri, ...)` wraps it for the SAF document and deletes the partial file on failure or cancel. See `IMPORT_EXPORT_FORMAT.md`.
- **Import** has two phases that share one function, `resolve`: `preview` reads the file (`BackupParser`: limits, strict UTF-8, validation, upgrade steps) and counts what would happen; `import` repeats `resolve` inside `db.withTransaction` and inserts with `OR IGNORE`, so the preview and the result cannot differ and the library is never half-changed. Records already present are skipped, never overwritten; collections and tags are matched by id or name; relations are only added for items that were added.
- **Local data.** `LocalDataRepository.usage` measures the database, `files/items` and `files/covers` (original files), `cache/thumbnails` (Coil's disk cache, fixed in `LinkSpaceApp.newImageLoader`), and the rest of `cache/` (temporary). Clearing the last two cannot reach the first two. `deleteLibrary` deletes rows in one transaction, cancels reminders, removes `items/` and `covers/` and clears thumbnails. Settings stay. Sync triggers see the deletions, so while signed in the removal reaches the cloud.
- **Account deletion** (unchanged flow, one new check): fresh sign-in, delete cloud documents (and files when `fileSync` is on), verify the library is gone, delete the Firebase account.
- **Android backup** is off (`allowBackup="false"` and `data_extraction_rules.xml`).
- **Privacy text** is `strings.xml` (`privacy_*`), shown by `PrivacyPolicyScreen`. `PRIVACY.md` lists what the policy may claim. Security findings and open risks: `SECURITY_REVIEW.md`.
- Routes: `Routes.DATA`, `Routes.PRIVACY`. No new table, database version still 5. JVM tests use the `org.json` test dependency because Android's copy is stubbed in unit tests.

## Trash and reading status (Milestone 7)

- **Soft delete.** `ItemRepository.moveToTrash` sets `saved_items.deletedAt`; every library, search, count, Revisit and export query already filters `deletedAt IS NULL`. Reminder queries now join the item so a trashed item has no pending reminder; `ReminderProcessor` skips it because `getById` hides it. `restore` clears `deletedAt` and schedules the item's open reminders again. `delete` (permanent) still removes the row, its files and its reminder jobs, and works on live and trashed items. `purgeExpired` runs from `LinkSpaceApp.onCreate`.
- **Undo.** `ItemRepository.trashed` is a `SharedFlow` of the ids just trashed. `TrashUndoHost` (in the `Scaffold` of `LinkSpaceNavHost`, backed by `TrashUndoViewModel`) turns it into a snackbar with Undo, so any screen can delete and the message survives navigation.
- **Sync interaction.** Deletion removed the row, which queued a cloud tombstone, and tombstones are final. Trash must stay reversible, so `SyncEngine.buildDoc` returns nothing for a trashed item (no upload, no tombstone) and `applyItem` ignores a live cloud copy for a trashed local item. A real deletion still wins. Reading status and `queuedAt` are local only: `withLocalFieldsOf` keeps them when a cloud copy replaces the row, so the Firestore rules and document shape did not change.
- **Reading.** `readStatus` (`ReadStatus`) and `queuedAt` live on `saved_items`. `observeUpNext` orders items being read first, then the queue by `queuedAt`, and leaves out done and archived items. `RevisitRepository` adds the list to `RevisitData`. These updates do not touch `updatedAt`.
- **Screens.** `feature/trash` (Trash, undo host), `feature/reader` (text-only note reader, reuses `ItemDetailViewModel`), reading chips in the item screen, an Up next section in Revisit. Routes `Routes.TRASH`, `Routes.READER`.

## Strings and i18n

All user-visible text lives in `res/values/strings.xml`. Add `values-xx/strings.xml` to add a language.

## Not built yet

Encrypted backups, files inside backups, CSV import, synced reading status and preferences, Trash for collections and tags, a reading-status filter in Search, collection cover sync, realtime listeners.
No ads, billing, premium or AI code or dependencies, by decision.
