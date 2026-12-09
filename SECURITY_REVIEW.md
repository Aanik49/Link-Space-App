# Security review (Milestone 6)

Scope: the code at the end of Milestone 6. Method: reading the code, the merged manifest and the Firebase rules, plus the tests named below. This is a review by the developer's assistant, not an independent audit.

## Changes made because of this review
| Finding | Change |
|---|---|
| `allowBackup="true"` with no rules: Android Auto Backup would copy the database (the whole saved library) and files to the user's Google Drive and to a new phone, out of step with sign-in and sync state | `allowBackup="false"` plus `res/xml/data_extraction_rules.xml` excluding every domain from cloud backup and device transfer. Users have Export instead |
| Account deletion removed the cloud documents and then the account without checking the cloud was really empty | `SyncRepository.deleteAccountAndCloudData` now checks `libraryExists` after `deleteAll`; if anything is left it stops and keeps the account so the user can retry |
| Image loader disk cache was in an unnamed folder, so "clear thumbnails" could not be exact | Fixed folder `cache/thumbnails` (100 MB cap), shown and cleared separately from temporary files |
| No way to restore or delete data | Import is validated and all-or-nothing; delete library asks twice (checkbox and button) and says what happens when signed in |

## Review by area

**Room database.** Private storage, queries use bound parameters (no string-built SQL except the existing Search builder, which was reviewed in Milestone 4). Foreign keys cascade. Not encrypted (see risks). New `BackupDao` only uses fixed queries.

**Imported files (attachments).** `FileImporter`: content URIs only, rejects this app's own FileProvider authority, 100 MB cap while copying, extension forced from the MIME type, name stripped of path characters, PDF header and image bounds checked, copied into `files/items/<id>/`. Backups contain **no** file data and no paths: an import never writes a file and never uses a path from the file (`attachmentName` is display text, stripped to a bare name; test `path from the backup is never used for attachments`).

**JSON parsing (backup import).** `org.json` builds plain JSON values only: there is no object deserialization, reflection or code in the file. Limits: 25 MB (counted while reading, so a huge file is refused early), strict UTF-8, nesting at most 24 (a deeply nested file cannot overflow the stack; tested with 50,000 levels), at most 100,000 items and 500,000 relations, text lengths capped, timestamps range-checked. Memory: the file is held in memory, so the worst case is about 25 MB of text plus the parsed objects.

**File path handling.** `deleteFolderOf` resolves the canonical path and only deletes direct children of `items/` or `covers/`. Delete library, clear thumbnails and clear temporary files work on fixed folders and never take a path from data. Ids from a backup must match `[A-Za-z0-9_-]{1,64}` (so an id can never carry `../`; tested).

**URI handling.** Export and import use the Storage Access Framework (`CreateDocument`, `OpenDocument`): the user picks one document and the app gets access to that one only. No storage permission. The export is written to the chosen URI; on failure or cancel the partial document is deleted.

**URL validation.** Saved links are opened with `ACTION_VIEW`, so a bad scheme would be dangerous. Import runs every URL through `UrlNormalizer`: http and https only, no user info, length limit, host with a dot. `javascript:`, `file:`, `intent:` and `user:pw@host` links are rejected and listed in the preview (test `unsafe ids and urls are rejected and reported`). Thumbnail addresses must be http(s) or are dropped.

**Firebase rules.** Re-read `firestore.rules` and `storage.rules`: owner-only under `users/{uid}`, field whitelist and type checks, size limits that are not smaller than what the app writes (title 2,000 against the app's 500; note 100,000), `serverUpdatedAt == request.time`, attachment path inside the owner's folder, default deny. Delete is allowed for the owner in every collection that account deletion touches. Not done: the rules unit tests in `firebase/rules-tests` have never run (the emulator download was not allowed).

**Sensitive logs.** The app contains no `Log.*`, `println` or Timber calls. Crashlytics is off until the user opts in, and the app sets no custom keys, so saved links and notes are not attached to crash reports. Exception messages are not shown to the user except the short cloud messages.

**Crash reporting data.** Stack traces, device model, OS and app version, installation id. Described in the policy.

**Exported components** (merged manifest). Ours: `MainActivity` (launcher) and `ShareActivity` (Share Sheet target, only `text/plain`, `image/*`, `application/pdf`). Library components that must be exported: Firebase Auth `GenericIdpActivity` and `RecaptchaActivity`, Play services `RevocationBoundService`, WorkManager `SystemJobService` and `DiagnosticsReceiver`, `ProfileInstallReceiver` (these are protected by system or signature permissions). Debug builds also have Compose `PreviewActivity`. Our `RescheduleReceiver` and the `FileProvider` are not exported. The FileProvider only shares `files/items/`.

**Intent filters.** `ShareActivity` copies shared files immediately and checks type and content (`FileImporter.inspect`). `MainActivity` reads one string extra (an item id) that the app's own notifications set; another app can send it too, which can only open that item's detail screen inside LinkSpace and returns nothing to the sender.

**Permissions.** See below.

## Permissions
| Permission | Source | Why | Needed? |
|---|---|---|---|
| `INTERNET` | app | read page details and previews; cloud backup | yes |
| `POST_NOTIFICATIONS` | app | reminders and summaries; requested only when the user sets one | yes |
| `RECEIVE_BOOT_COMPLETED` | app | set reminders again after a restart | yes |
| `ACCESS_NETWORK_STATE`, `WAKE_LOCK`, `FOREGROUND_SERVICE` | WorkManager | run background work (metadata, sync) when the network is back | library |
| `USE_BIOMETRIC`, `USE_FINGERPRINT` | Firebase Auth / biometric library | not used by the app; never prompted | library |
| `READ_GSERVICES` | Google Play services | Firebase | library |
| `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` | AndroidX | protects internal receivers | library |

No storage, media, contacts, location, camera, microphone or phone permission. Files come through the system picker.

## Remaining risks
1. **The database and exported files are not encrypted.** Another app cannot read the private folder, but a rooted phone, a forensic copy or an `adb` backup of a debuggable build can. A JSON export is plain text: whoever has the file has the library. Encrypting the database (SQLCipher) was not added. The export dialog tells the user to keep the file private.
2. **Cloud deletion is client-side.** It runs from the phone after a fresh sign-in, is verified, and fails safe, but it is not a server-side recursive delete (needs Blaze). Data a client could not delete would remain.
3. **App Check is not enforced.** The debug token is not registered and enforcement is off, so the rules and sign-in are the only gate.
4. **Rules tests have not run.** The rules were read, not executed.
5. **Import holds the whole file in memory** (25 MB cap). A hostile but valid file at the cap still costs memory and a few seconds.
6. **Import cannot prove a backup is genuine.** It validates structure, not origin. A backup can add items the user did not expect; the preview exists for that reason, and nothing is overwritten.
7. **Device tests wipe the app's data** (uninstall); always back up first.
8. **Not independently verified:** Play Data safety wording, real account deletion against Firebase, restore on a second device.
