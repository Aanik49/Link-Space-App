# Firebase setup for LinkSpace (optional cloud backup and sync)

LinkSpace works fully without any of this. Without `app/google-services.json` the build is local-only: the Profile screen says cloud backup is not set up, and no Firebase code runs.

Nothing in this guide is filled in for you. The project ID, app ID, API key and OAuth client IDs are created by Firebase for your own project. They are never committed (`google-services.json` is in `.gitignore`).

## 1. Create the project and register the app

1. Open https://console.firebase.google.com and choose **Add project** (or pick an existing one).
2. Project overview, **Add app**, Android. Package name: `com.linkspace.app` (exactly). Nickname: LinkSpace. Skip the SHA field for now, you add it in step 2.
3. Download **google-services.json** and put it at `app/google-services.json`. Do not commit it.

## 2. SHA fingerprints (needed for Google sign-in)

Google sign-in only works for apps whose signing certificate is registered. Register one SHA-1 and SHA-256 for each key that signs a build you install:

- **Debug key** (your own test builds). In PowerShell:
  ```powershell
  keytool -list -v -keystore "$env:USERPROFILE\.android\debug.keystore" -alias androiddebugkey -storepass android -keypass android
  ```
  or run `./gradlew signingReport` and read the `debug` variant.
- **Release / upload key**: from your own keystore with the same `keytool` command.
- **Google Play app signing key**: Play Console, your app, Test and release, App signing. Copy the SHA-1 and SHA-256 of the **App signing key certificate**. Builds installed from Play are signed with this one, not your upload key.

Add each one in Firebase: Project settings, Your apps, LinkSpace, **Add fingerprint**. Then download `google-services.json` again and replace the old file.

## 3. Authentication

1. Build, Authentication, Get started, Sign-in method, **Google**, Enable. Set the project support email.
2. After enabling Google and adding the SHA fingerprints, the new `google-services.json` contains a **Web client** (`client_type` 3). The build turns it into the string `default_web_client_id`, which the app uses for Google sign-in. If the app shows "Google sign-in is not configured", that client is missing from the file: re-download it.

## 4. Firestore and Storage, and the security rules

1. Build, **Firestore Database**, Create database. Choose a region (cannot be changed later). Start in production mode, the rules below replace the default.
2. **Free plan (current setting):** skip Storage. Firebase Storage needs the paid Blaze plan. With `CloudConfig.fileSync = false` (the default) only links, articles, videos, social posts and notes sync; images, PDFs and files stay on the device. To sync files later: upgrade to Blaze, enable Storage, publish `firebase/storage.rules`, set `fileSync = true`.
   (Original step) Build, **Storage**, Get started. Cloud Storage for Firebase may require the pay-as-you-go (Blaze) plan for new projects. That is a Firebase account setting for you, the developer. The app has no billing or purchases. Set a budget alert if you enable it.
3. Deploy the rules from the `firebase/` folder:
   ```powershell
   npm install -g firebase-tools
   firebase login
   cd firebase
   firebase use <your-project-id>
   firebase deploy --only firestore:rules,storage
   ```
   `firebase/firestore.rules` and `firebase/storage.rules` are the rules. Read them before deploying: only `users/{uid}/...` is reachable, only by that signed-in user, with typed and size-limited fields. Everything else is denied.

## 5. App Check (recommended)

App Check makes Firestore and Storage reject requests that do not come from your real app.

1. Build, **App Check**, Apps, LinkSpace, register **Play Integrity**. It needs the app published on Google Play (at least internal testing) and the Firebase project linked to a Google Cloud project.
2. **Debug builds** use the debug provider. Run the debug build once and find the line `Enter this debug secret into the allow list in the Firebase Console` in Logcat (tag `DebugAppCheckProvider`). Add it under App Check, Apps, Manage debug tokens.
3. Turn on **Enforce** for Firestore and Storage only after you have tested sign-in and sync with App Check on. Enforcing too early blocks your own testing.

## 6. Crashlytics (optional)

Release, **Crashlytics**, Enable. The app never sends crash reports unless the user turns on "Send crash reports" in Profile.

## 7. Build and run

```powershell
./gradlew assembleDebug
```
With `google-services.json` present the Google Services and Crashlytics Gradle plugins are applied automatically. Open Profile: it shows Guest and **Connect Google account**.

## 8. Test the rules locally (optional)

```powershell
cd firebase/rules-tests
npm install
cd ..
npx firebase-tools emulators:exec --only firestore,storage --project demo-linkspace "npm --prefix rules-tests test"
```
Needs Node.js and Java. These tests were written but have not been run in this repository's own build.

## Google Play account deletion

Play requires in-app account deletion and a web link where users can ask for deletion. The app has the in-app flow (Profile, Delete account and cloud data). You must add the web page or form link yourself in Play Console, App content, Data safety.
