# Privacy documentation

The user-facing text is in the app (Profile, Privacy Policy; strings `privacy_*` in `strings.xml`). This file is for the developer: what the architecture really does, so the policy never claims more than the code supports.

## Data map

| Data | Where | Leaves the device? |
|---|---|---|
| Saved items, collections, tags, reminders, notes | Room database, app private storage | Only to Firestore, only if the user signs in with Google (text items: LINK, ARTICLE, YOUTUBE, SOCIAL, NOTE) |
| Imported images and PDFs | `files/items/`, `files/covers/` | No. Storage upload exists in code but is off (`CloudConfig.fileSync = false`, free plan) |
| Preview thumbnails | `cache/thumbnails/` | Downloaded from the saved website's image host when shown |
| Settings (theme, layout, reminder times, onboarding, crash-report choice) | DataStore | No |
| Google account id, email, name, photo link | Firebase Authentication (cloud), shown on Profile | Yes, after sign-in |
| App Check token | Firebase | Yes, with every Firestore call after sign-in |
| Crash details | Firebase Crashlytics | Only if the user turns crash reports on (default off, `firebase_crashlytics_collection_enabled=false`) |
| Web pages for metadata | Fetched by the phone directly (`MetadataFetcher`, `SafeHttp`: public hosts only, size and redirect limits) | The site sees the phone's IP address |

No analytics SDK, no ads SDK, no billing, no AI. Android Auto Backup and device transfer are switched off (`allowBackup="false"` plus `data_extraction_rules.xml`).

## Claims the policy may and may not make
- May say: guests send nothing of their library to Firebase or the developer; signed-in users upload text items to Firestore under their own uid; there are no ads, subscriptions or analytics; export and deletion exist.
- Must not say: "never shared" or "never leaves your device" (Google processes the cloud copy; web sites see requests), "end-to-end encrypted" (it is not; data is encrypted in transit and at rest by Google, readable by the Firebase project owner), or "all data is deleted instantly".
- If `fileSync` is turned on, update `privacy_b_signin` and `privacy_b_local` (images and PDFs would be uploaded to Cloud Storage).
- If Analytics, Performance, Remote Config or any other SDK is added, update the policy and the Play Data safety form first.

## Deletion
- Trash: deleting an item moves it to the Trash for 30 days (Profile, Data management, Trash). After that it is deleted for good. While an item is in the Trash it is still on the phone, and if the user is signed in its cloud copy is also still there until it is deleted for good. The policy must not say "deleted immediately".
- Local: Data management, Delete local library (records, imported files, thumbnails; settings kept). Signed in: the removal is also sent to the cloud at the next sync, and the dialog says so.
- Cloud: Profile, Delete account and cloud data: fresh Google sign-in (same account), deletes every document under `users/{uid}` (batched, client side), checks that nothing is left, then deletes the Firebase account. Signing out never deletes cloud data.
- Limit: the cloud deletion runs from the phone, protected by the owner-only security rules. A server-side recursive delete (Cloud Function or the "Delete User Data" extension) needs the Blaze plan, which this project does not use. If a step fails the account is kept so the user can retry.

## Manual setup before publishing (Google Play)
1. Publish this policy at a public URL and enter it in Play Console. Add a contact address to it.
2. Data safety form: declare account info (email, name, user id), user-generated content (links, notes), crash logs (optional), device or other ids (Firebase installation id, App Check). Data is encrypted in transit; users can request deletion.
3. Account deletion: Play requires the in-app path (done) **and** a web page where users can ask for deletion without installing the app. Create it and enter the URL in the Data safety form.
4. Firestore region, retention and the Firebase project owner are chosen in the console (`FIREBASE_SETUP.md`). Put the region in the policy if you want to state it.
5. Register the App Check Play Integrity provider and turn on enforcement for Firestore when ready.
