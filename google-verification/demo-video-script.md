# Demo video script and shot list

Google's requirements (restricted scope verification page): upload to YouTube as **Unlisted**, in **English**, show the full OAuth grant flow, show the **consent screen with the app name**, show the **browser address bar containing the OAuth client ID**, show how the app uses each restricted scope, and if there is more than one OAuth client (Android + iOS), show data access on **each** client.

Length: 3 to 5 minutes. Record the phone screen (Android: built-in screen recorder; iPhone: Control Centre → Screen Recording). Add short text captions or speak in English. No music needed.

## Before recording

- Use a test Gmail account that has a few bank alert / receipt emails, not your personal inbox (the video is seen by Google reviewers).
- Fresh install, or disconnect all inboxes first, so the consent screen appears.
- Hide notifications (Do Not Disturb).
- Have the Google Cloud Console open on a computer: **Google Auth Platform → Clients**, showing the Android and iOS client IDs.

## Shot list

| # | Shot | What to show / say |
|---|---|---|
| 1 | Title card (5 s) | "WealthWise: OAuth verification demo. Scope: gmail.readonly. Project ID: <your-project-id>." |
| 2 | Cloud Console, Clients page (15 s) | Show the Android client ID and iOS client ID. Say: "WealthWise uses these two OAuth clients." |
| 3 | Android: open app → Settings → **Connect Gmail** (15 s) | Say: "The user taps Connect Gmail to import spending from bank alert emails." |
| 4 | Android: account picker → consent screen (30 s) | Pick the test account. Pause on the consent screen so the **app name "WealthWise"** and the permission "Read your email messages and settings" are readable. *Android uses Google Play services, so there's no browser address bar. Say: "On Android, consent is shown by Google Play services for client ID ….apps.googleusercontent.com."* Tap **Allow**. |
| 5 | Android: sync and results (45 s) | Show the sync progress, then the **Spending** list. Open one transaction and, side by side or right after, show the matching email in the Gmail app: same amount, merchant and date. Say: "WealthWise reads the amount, currency, merchant and date from the email body on the device." |
| 6 | Android: data use (30 s) | Show Home (category donut), Budgets, Summary. Say: "This is the only use of Gmail data. It stays on the phone; the app has no server." |
| 7 | Android: disconnect (20 s) | Settings → disconnect the inbox → choose delete transactions. Say: "Disconnecting revokes access and deletes the imported data." |
| 8 | iOS: Settings → **Connect Gmail** (15 s) | Same as 3 on iPhone. |
| 9 | iOS: Google sign-in in the in-app browser (40 s) | This flow opens a secure browser sheet (ASWebAuthenticationSession). **Tap the address bar / zoom so `client_id=….apps.googleusercontent.com` is visible.** Sign in, pause on the consent screen showing "WealthWise", tap **Continue/Allow**. |
| 10 | iOS: results (30 s) | Show the imported transactions and one matching email, as in 5–6. |
| 11 | iOS: disconnect (15 s) | Same as 7. |
| 12 | Privacy policy (15 s) | Open the homepage and the privacy policy in a browser, scroll to the Limited Use statement. |

## Tips

- The consent screen in the video must show the same app name and logo you submitted.
- If the iOS address bar is too small, use the screen recorder's zoom in editing, or rotate to landscape.
- If the Android consent screen hides the client ID, also show the client ID in the Cloud Console (shot 2) and mention it in the YouTube description. If Google still asks for the client ID in a browser address bar for Android, reply explaining that the Android flow is native (Google Play services) and point to the iOS part of the video, where the address bar is shown.
- Put the client IDs and a 2–3 line description in the YouTube video description too.
