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

### Milestone 4: Revisit and portability
Revisit logic, reminders with WorkManager and notifications, import and export.

### Milestone 5 (optional, later)
Google sign-in and cloud sync, using the `sync_operations` outbox table.

## Test status
- Unit tests (JVM, `./gradlew testDebugUnitTest`): 56 pass. Milestone 3 adds `LibraryQueryTest` (filter, sort, search, scope keys) and an `og:type` parser test.
- Device tests (`./gradlew connectedDebugAndroidTest`): 11 pass on a Samsung phone. `LibraryRepositoryTest` runs the real repositories on an in-memory Room database: create, edit and delete a collection (items kept), one item in many collections, remove from a collection, edit and delete an item, archive and restore, favorite and unfavorite, add and remove tags, smart-collection counts.
- A device test run uninstalls the app and wipes its data. Back up first (see `ARCHITECTURE.md`, Device tests) or use an emulator.
- Checked by hand on a phone: v2 to v3 upgrade over real data, Home, Inbox, Collections, a collection page, item details, the Add sheet.
- Not checked by hand: PDF import through the Add sheet, collection cover picking, bulk selection actions, grid/list preference across restart. They are covered only by the manual steps in the milestone report.

## Known limits
- Search is in memory over the whole library (title, URL, domain, site, description, note, tags, collection names). Fine for thousands of items, not for hundreds of thousands.
- Delete is permanent and asks first. There is no trash or undo yet.
- Each opening of the Add sheet keeps a small ViewModel in the activity store until the app process ends.
- Remote metadata cannot be fetched through a device-level HTTP proxy with the DNS guard bypassed. The HTTPS-only and public-host rules still apply.
- Reminder status is shown read-only. Creating reminders belongs to Milestone 4.
