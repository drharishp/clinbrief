# ClinBrief — Backup & Cross-Account Export Guide

This repository contains the complete **ClinBrief** Android source code, resources, Gradle configuration, Firestore schema (`firebase-blueprint.json`), security rules (`firestore.rules`), and automated rule tests (`firestore.test.js`).

## 1. Create a Backup from AI Studio
From the Google AI Studio top/settings menu, choose one of:
- **Download ZIP** — downloads the full Android project archive to your computer.
- **Push to GitHub** — saves the project to a GitHub repository so you can import it into another Google AI Studio account or clone it in Android Studio.

*(Optional)* You can also export an **APK** or **AAB** from the same settings menu if you want an installable build right away.

## 2. Moving to Another Google Account
Because Firebase Authentication (Google Sign-In) and Cloud Firestore are currently linked to the original account's Firebase project, follow these steps if you want the new Google account to own the backend as well:

### Option A: Re-import into Another Google AI Studio Account
1. Push this project to GitHub (or upload/import the repo into the new Google AI Studio account).
2. Ask the AI Studio assistant in the new account to **re-provision Firebase** for this app using the included `firebase-blueprint.json` and `firestore.rules`.
3. Once provisioned, the new account's `app/google-services.json`, `app/src/main/res/values/firebase_applet_config.xml`, and Firestore security rules will be linked automatically.

### Option B: Connect Your Own Firebase Project (Android Studio)
1. Open the exported project in **Android Studio** (or create a Firebase project in the [Firebase Console](https://console.firebase.google.com/) under your target Google account).
2. Enable **Authentication → Google** sign-in and create a **Cloud Firestore** database.
3. Register an Android app in Firebase with:
   - **Package name (`applicationId`)**: `com.aistudio.clinbrief.kxmrpt`
   - **SHA-1 signing fingerprint**: add your keystore's SHA-1 (if you reuse `debug.keystore.base64` from this repo, decode it to `debug.keystore` at the project root).
4. Replace `app/google-services.json` with the new file downloaded from Firebase Console.
5. Update `app/src/main/res/values/firebase_applet_config.xml` so `firestore_database_id` matches your new database ID (typically `(default)` if using the default Firestore database).
6. Deploy `firestore.rules` to your new Firebase project (`firebase deploy --only firestore:rules`).
