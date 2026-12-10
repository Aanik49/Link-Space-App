# LinkSpace Implementation Plan

Tagline: Your Personal Internet Library.
Free, no ads, no premium, no AI, no login required, offline-first.

## Toolchain (verified by a real build on 2026-12-09)

| Item | Choice | Why |
|---|---|---|
| Android Gradle Plugin | 9.5.3 | Latest stable. Built-in Kotlin, so no `kotlin-android` plugin. |
| Gradle | 9.6.0 | Wrapper in repo. Matches AGP 9.5. |
| Kotlin | 2.4.21 + Compose compiler plugin | Latest stable 2.4 patch. |
| KSP | 2.3.15 | Used by Room and Hilt. No kapt. |
| JDK to run Gradle | 17 to 25 | Android Studio JBR works. Bytecode target is 17. |
| minSdk | 26 (Android 8.0) | Covers nearly all active phones. Adaptive icons and java.time without desugaring. |
| targetSdk | 36 | Current platform behaviour. |
| compileSdk | 37.1 | Current AndroidX releases require it. |
| Compose BOM | 2026.12.00 | One BOM pins every Compose artifact. |
| Room 2.8.5, DataStore 1.2.1, Hilt 2.61, Navigation 2.10.2, Coil 3.7.0 | | Latest stable of each. |

## Milestones

### Milestone 1: Foundation (done)
- [x] Gradle project, version catalog, wrapper
- [x] Material 3 theme: dark default, light supported, palette, type, spacing, shapes
- [x] Components: primary and secondary buttons, card, search bar, empty / loading / error states
- [x] Bottom navigation: Home, Inbox, Collections, Revisit, Profile
- [x] Onboarding: welcome, intro pages, Continue as Guest, choice saved in DataStore
- [x] Five screen foundations with real empty states (no fake data)
- [x] Room: SavedItem, Collection, ItemCollectionCrossRef, Tag, ItemTagCrossRef, Reminder, SyncOperation
- [x] DataStore: theme, onboarding done, grid/list
- [x] Hilt modules for database, DAOs and DataStore
- [x] Unit tests: converters, preferences
- [x] `assembleDebug`, `testDebugUnitTest`, `lintDebug` pass

### Milestone 2: Save engine (done, see test status below)
- [x] Share Sheet target `ShareActivity`: SEND text/plain, image/*, application/pdf; SEND_MULTIPLE image/*, application/pdf
- [x] Save sheet: title, domain, type, collections (with inline create), tags, note, favorite, Save. Default is Inbox
- [x] URL validation and normalizing; tracking params and fragments removed; YouTube short and long links match
- [x] YouTube, Instagram and other social links saved as bookmarks (no downloading)
- [x] Open Graph, Twitter card and HTML title fallbacks; YouTube uses oEmbed. No JavaScript runs
- [x] Offline-first: save never waits for the network. Missing details queue a WorkManager job that runs when online (up to 5 tries)
- [x] Images and PDFs copied to `files/items/<id>/`; type and content checked; 100 MB cap; `content://` only
- [x] Duplicate links: banner with Update existing, Open, or Save as a separate copy. Nothing is deleted or overwritten
- [x] SSRF guard: HTTPS and port 443 only, public IPs only (checked on every DNS answer and every redirect hop), 5 redirects, 512 KB cap, timeouts
- [x] Home and Inbox list real items (grid or list from Profile). Collections lists collections with counts
- [x] Room v2 with a migration from v1 (verified on a phone with a v1 database)
- [x] 39 unit tests

Not in Milestone 2: item detail screen, editing, delete, search, in-app "add" button (items come in through the Share Sheet only), file duplicate detection, collection detail screens.

### Milestone 3: Personal library (done, see test status below)
- Browser screen over any slice of the library (`LibraryScope`): Inbox (all items), five smart collections, user collections. Search, filter (All, Links, Videos, Images, Articles, PDFs, Notes), five sort orders, grid/list toggle, multi-select with Select all, per-card menu.
- Bulk and single actions: favorite, archive, delete (confirmed, hard delete), add to collections, manage tags, remove from this collection.
- Collections: create, edit (name, description, icon, colour, cover image), delete. Deleting a collection never deletes its items (join rows only). An item can be in many collections.
- Item details: preview (image, first PDF page, thumbnail or type icon), title, link with Copy, domain, type, saved and last-opened dates, note, collections, tags, favorite and archive state, read-only reminder status, open/share/edit title/edit note/change collections/manage tags/archive/delete. Links say plainly that the page itself is not stored.
- Add manually (+ button on Home and Inbox): Link, Note, File (system picker, PDFs and images, private copy in app storage).
- Six empty states, each pointing to Android Share.
- Database v3: `collections.coverPath` (migration 2 to 3, existing data kept). New item type ARTICLE (set from `og:type=article`).
- Not in Milestone 3: reminders UI, Revisit, trash or undo, full-text search across file contents.

### Milestone 4: Search and rediscovery (done, see test status below)
- Global Search screen (search icon on Home): titles, URLs, domains, site names, descriptions, notes, tags and collection names. Offline, Room-backed, debounced, paged by a growing window, query kept across navigation and process death. Clear button, result count, loading, error and empty states with a Clear filters action. Suggestions (your tags, collections, sources) while the box is empty.
- Filters (combine freely): content type, collection, tags, favorites, archive (hide, include, only), date saved (7 days, 30 days, year), source domain. Sorts: recently saved, oldest, A to Z, recently opened, recently modified.
- Recently opened: `lastOpenedAt` is written when an item is opened, at most once a minute per item.
- Revisit tab: On This Day, Forgotten saves (period 7, 14, 30, 60 or 90 days, default 30), Recently opened, Remind me, Weekly recap (saved and opened in the last 7 days, most-used collections, content types). Real database data only.
- Reminders: Tomorrow, In 3 days, In 7 days (at your preferred time), or a custom date and time. Edit, cancel, mark done. WorkManager schedules them. They are re-queued after reboot, app update, clock or time zone change. Tapping the notification opens the item.
- Reminders and Revisit settings (Profile, or the gear on Revisit): notifications on or off, forgotten period, daily nudge, weekly recap (Sundays), preferred time, quiet hours.
- Database v4: `reminders.notifiedAt`, indexes on `updatedAt`, `domain`, `type`, `isArchived` (migration 3 to 4, data kept).
- Not in Milestone 4: recent searches (privacy), full-text index, import and export, Browser screen paging.

### Milestone 5: Optional Firebase backup and sync (built; cloud side not verified, see test status)
- Guest stays the default. Google sign-in (Credential Manager), Firebase Auth, Firestore, Storage, App Check and opt-in Crashlytics are in the code. They switch on only when `app/google-services.json` exists; without it the build is local-only and the Profile card says so. Setup steps: `FIREBASE_SETUP.md`.
- Profile: guest status, Connect Google account, account info, sync status (syncing, offline with waiting count, failed count, last sync), Sync now, Sign out, Delete account and cloud data (confirm, sign in again, deletes Firestore, Storage and the Firebase account; the library on the device stays), crash-report switch.
- Sync: Room stays the source of truth. Database triggers fill an outbox, WorkManager pushes and pulls with a network constraint and exponential backoff, a server-time cursor means only changes are read. On the free Firebase plan (current) only links, articles, videos, social posts and notes sync; images, PDFs and files stay on the device (`CloudConfig.fileSync = false`). With file sync on, PDFs and images up to 25 MB sync as files.
- Guest to Google: empty cloud means upload, existing cloud means a merge decision first (nothing is overwritten or deleted). Merge dedupes by normalized link and collection name. Interrupted runs resume. Verified before marked done.
- Conflicts: whole-record newest `updatedAt` wins; a deletion is final; documented in `ARCHITECTURE.md`.
- Rules: `firebase/firestore.rules`, `firebase/storage.rules`.
- Database v5. Not in Milestone 5: synced preferences (`settings/preferences`), avatar upload, collection cover sync, realtime listeners, a local "delete this device's library" option, thumbnail upload (web thumbnails are links).

### Milestone 6: Data export, import, privacy and security (built, device tests pass, screens not yet looked at on the phone)
- Profile, Settings and the Profile Privacy section lead to **Data management**: storage usage in four separate kinds (records, original files, thumbnail cache, temporary files), Export library (JSON), Export item list (CSV), Import backup, Clear cached thumbnails, Clear temporary files, cloud backup status with sign out and Delete account and cloud data, Privacy Policy, Delete local library.
- Export and import use the Storage Access Framework only (no storage permission). Export streams to the chosen file, shows progress, can be cancelled and removes a partial file. Import validates, shows a preview (add, skip, duplicates, rejected records and why, ignored fields), asks for confirmation, then writes in one transaction. Existing data is never overwritten. Format and rules: `IMPORT_EXPORT_FORMAT.md`.
- Delete local library: checkbox plus button; says what happens when signed in (the removal reaches the cloud at the next sync). Cloud account deletion is verified before the account is removed.
- In-app Privacy Policy (`strings.xml`), `PRIVACY.md` (developer notes and the Play checklist), `SECURITY_REVIEW.md`, `DATABASE_SCHEMA.md`.
- Android Auto Backup and device transfer switched off (`allowBackup="false"`, `data_extraction_rules.xml`).
- Not in Milestone 6: file bytes in backups (images and PDFs are not exported), importing CSV, encrypted backups, database encryption, a server-side recursive cloud delete (needs Blaze), trash or undo.

### Milestone 7: Trash, Undo and reading status (built; unit tests pass; device tests not yet run, see test status)
- **Trash.** Deleting an item (item screen, selection bar, item menu) moves it to the Trash instead of removing it. Rows, files, tags, collections and reminders stay, so Restore brings back exactly what was there. Items stay 30 days (`TrashPolicy`), then `ItemRepository.purgeExpired` deletes them for good at app start. The Trash screen (Profile, Data management, Trash) lists items with days left and offers Restore, Delete for good and Empty Trash (both ask first).
- **Undo.** A snackbar "Moved to Trash, Undo" (10 s) appears on whatever screen the user lands on, including after deleting from the item screen. A newer delete replaces the older message.
- **Reading status.** Every item has Unread, Reading or Done (item screen chips). Stored in `saved_items.readStatus`.
- **Up next.** The user adds items to a reading list (`queuedAt`) from the item screen, the item menu or the selection bar. Revisit shows an "Up next" section first: items being read, then the queue in the order it was made, with a "Mark as done" button. Done and archived items leave the list.
- **Reader.** Items with a note have "Read note": a text-only page with larger type, A− and A+, and Mark as done.
- Database version 5 to 6 (`MIGRATION_5_6`: two new columns, nothing else changes). Backup format stays at schema version 1: `readStatus` and `queuedAt` are new optional item fields (an older backup imports as unread; an older app reading a new backup reports them as ignored fields). CSV gets a last column `reading_status`.
- Sync: an item in the Trash is not uploaded and a newer cloud copy cannot bring it back; the cloud copy stays live until the item is deleted for good, then it is deleted in the cloud like before. Reading status and Up next are not synced and a synced edit does not reset them.
- Not in Milestone 7: Trash for collections or tags, a reading-status filter in Search, a status badge on list cards, restoring items deleted for good, syncing reading status.

### Milestone 8 (optional, later)
Ideas: smart lists (saved filters), duplicate finder, encrypted backups, attachments inside backups, file sync when a paid Firebase plan is chosen.

## Test status
- Unit tests (JVM, `./gradlew testDebugUnitTest`): all pass (56 earlier plus Milestone 4 `RevisitLogicTest` and `SearchSqlTest`). Milestone 3 adds `LibraryQueryTest` (filter, sort, search, scope keys) and an `og:type` parser test.
- Device tests (`./gradlew connectedDebugAndroidTest`): 28 pass on a Samsung phone (11 library plus 17 in `Milestone4Test`: search by title, URL, domain, note, tag, collection; combined filters; sorting; window limit; recently opened debounce; On This Day; forgotten period; weekly counts; reminder set, replace, cancel, done and WorkManager state; reschedule after restart; processor with a fake notifier incl. quiet hours and notifications off; preferences across restart). Library test, earlier: `LibraryRepositoryTest` runs the real repositories on an in-memory Room database: create, edit and delete a collection (items kept), one item in many collections, remove from a collection, edit and delete an item, archive and restore, favorite and unfavorite, add and remove tags, smart-collection counts.
- A device test run uninstalls the app and wipes its data. Back up first (see `ARCHITECTURE.md`, Device tests) or use an emulator.
- Checked by hand on a phone: v3 to v4 upgrade over real data (app starts, data kept, search icon shown); v2 to v3 upgrade over real data, Home, Inbox, Collections, a collection page, item details, the Add sheet.
- Not checked by hand: the Search, Revisit and Settings screens on the phone, the real Android 13 permission dialog, a real notification arriving, reboot rescheduling. Also not checked by hand: PDF import through the Add sheet, collection cover picking, bulk selection actions, grid/list preference across restart. They are covered only by the manual steps in the milestone report.

## Milestone 5 test status
- JVM: `ConflictPolicyTest` passes.
- Device (fake in-memory cloud, two simulated devices, real Room): 18 `SyncTest` cases pass: guest queues nothing; initial upload keeps ids, tags, collections and memberships; restore on a second device; nothing is echoed back; offline edit waits then syncs; newest edit wins; deletion propagates and an old device cannot restore an item; delete queued offline is not undone by a pull; merge dedupes links and collections and keeps local records; interrupted upload resumes without duplicates; failed uploads retry; PDF upload and restore; oversize file stays local; reminders sync; sign-out keeps the library; v4 to v5 migration checked on real phone data.
- Verified on a real phone with real Firebase (free plan): Google sign-in, first upload (5 text items in Firestore under `users/{uid}`), "up to date" status. Firestore rules published by hand in the console. Storage not enabled (needs Blaze).
- NOT verified: restore on a second device, Storage, App Check enforcement, Crashlytics, account deletion; earlier note: anything against real Firebase (Google sign-in, Firestore and Storage calls, App Check, Crashlytics, account deletion), because no `google-services.json` exists. The Firebase classes compile but have never run. The Firestore rules were written and have a test file (`firebase/rules-tests`) but were not run: the emulator needs a download that was not allowed here. Restore on a real second device is untested.

## Milestone 6 test status
- JVM: `BackupParserTest` (23 cases) passes: valid file, relationships, defaults, Unicode round trip, BOM, invalid JSON, wrong format, broken UTF-8, newer and unsupported schema, the upgrade mechanism (made-up step), unknown fields reported, truncated or edited file, unsafe ids and URLs, unknown type, duplicate ids, orphan relations, oversize text, file over the size limit, deep nesting, attachment path never used, CSV escaping, Unicode and formula guard.
- Device (real Room in memory, private temp folders): 15 `Milestone6Test` cases pass: JSON export content, CSV export, 5,000-item export, restore with relationships, importing twice adds nothing and overwrites nothing, same link under another id is a duplicate and names merge, id held by a deleted record, preview changes nothing, invalid JSON and unsupported schema leave the library untouched, an interrupted import rolls back, imports queue for the cloud only while signed in, cache clearing keeps records and original files, guest library deletion keeps settings, signed-in deletion queues cloud removal, export and import without network.
- Whole device suite on the Samsung phone: 62 pass (11 library, 17 Milestone 4, 15 Milestone 6, 19 sync).
- Lint: no errors (66 warnings, the same kinds as before). Debug build succeeds.
- NOT done: looking at the new screens on the phone (it was locked), real SAF picker round trip by hand, real cloud account deletion, a 100,000-item import on a device, release build re-check.

## Milestone 7 test status
- JVM: `TrashPolicyTest` (retention maths, reading status names) and three new `BackupParserTest` cases (reading status read, defaults and unknown values, exporter round trip and CSV column). All 112 JVM tests pass.
- Device: `Milestone7Test` (12 cases: Trash hides items and keeps rows, Undo ids and restore, restore keeps collections, tags and reminders, trashed reminders do not fire, purge after 30 days removes files, empty Trash, reading status and Up next order, Up next in Revisit, status survives Trash, migration 5 to 6 from the exported schema) and 3 new `SyncTest` cases (Trash and the cloud, a newer cloud copy does not restore a trashed item, reading status survives a synced edit). All pass on the Samsung phone: 77 device tests in total (11 library, 17 Milestone 4, 15 Milestone 6, 12 Milestone 7, 22 sync). Lint: no errors.
- Checked by hand on the phone: migration of a real library, Reading status chips, Add to Up next, Move to Trash with the Undo message, Undo, Revisit Up next section. NOT checked by hand: Trash screen, Reader, Empty Trash, 30-day purge on a real clock.

## Known limits
- Global Search uses SQL `LIKE '%word%'`, which cannot use an index, so it scans the filtered rows. Fine for tens of thousands of items. There is no full-text index. The Browser screen (Inbox, collections) still searches in memory.
- Reminder timing is inexact: WorkManager and Doze can delay a notification by minutes. No exact alarms (they need a special permission).
- One open reminder per item. The weekly recap is a rolling 7 days, sent on Sundays.
- Android 13 and later need the notification permission. If refused, reminders are saved but nothing shows; Settings and the item page say so.
- Deleting an item moves it to the Trash for 30 days; Undo and Restore are available. Deleting for good (Trash screen) cannot be undone.
- A trashed item stays live in the cloud copy (and on other signed-in devices) until it is deleted for good.
- Each opening of the Add sheet keeps a small ViewModel in the activity store until the app process ends.
- Remote metadata cannot be fetched through a device-level HTTP proxy with the DNS guard bypassed. The HTTPS-only and public-host rules still apply.
