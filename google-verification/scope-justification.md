# Scope justification text (paste into Google Auth Platform → Data Access)

Scope: `https://www.googleapis.com/auth/gmail.readonly` (restricted)

## Short answer for the "How will the scope be used?" box

> WealthWise is a personal budgeting app for Android and iOS. Its core feature is automatic expense tracking: it searches the user's Gmail for transaction emails (bank and credit card alerts, payment receipts and order confirmations), reads the amount, currency, date and merchant from each message body, and shows those transactions in the app as categorised spending with monthly budgets and summaries.
>
> The app calls users.messages.list with a search query (`q`) that targets transaction emails (bank sender domains plus terms such as "transaction alert", "debited", "receipt", "order confirmation", excluding promotions and OTP emails), then users.messages.get to read each matching message. All processing happens on the user's device. WealthWise has no backend server: Gmail data goes directly from Google's API to the phone, only the extracted transaction fields (date, amount, currency, merchant, subject line, message ID) are stored in the app's local database, and the rest of the email is discarded. No Gmail data is sent to the developer or any third party, used for advertising, sold, or read by humans. The user can disconnect an inbox in Settings, which revokes the token and optionally deletes the imported transactions.

## Why narrower scopes are not sufficient

> - `gmail.metadata` only returns headers and labels, not the message body, and does not allow the `q` search parameter. The transaction amount, currency and merchant are only in the body of bank alerts and receipts, and the app needs `q` to find these few emails without downloading the whole mailbox.
> - `gmail.labels`, `gmail.send`, `gmail.compose`, `gmail.insert` and `gmail.settings.*` do not allow reading message content at all.
> - `gmail.addons.current.message.readonly` / `.metadata` only work inside a Gmail add-on for the single message the user has open; WealthWise is a standalone mobile app that needs to import past and new transaction emails in the background.
> - `gmail.modify` and `https://mail.google.com/` give more access than needed (write/delete). We deliberately chose the read-only scope, the narrowest one that can read message bodies.
>
> There is no Gmail scope narrower than `gmail.readonly` that can search for and read the body of transaction emails, so this is the minimum access the feature needs.

## Answers for other questions in the form

- **Does the app store or transmit restricted scope data on a server?** No. WealthWise has no server. Restricted scope data is fetched directly from Gmail to the user's device, processed there and stored only in the app's local on-device database.
- **Is the data shared with third parties?** No.
- **The Android app shows ads (Google AdMob). Does Gmail data reach the ads?** No. Ad requests are plain requests with no keywords, content or extras; no Gmail data, transaction or any app content is passed to the ads SDK, and ads are not targeted with it. This is stated in the privacy policy (sections 2 and 7). Reviewers may ask about this because restricted-scope data must never be used for advertising.
- **Which OAuth clients use the scope?** One Android client (package `app.wealthwise`) and one iOS client (bundle ID `com.dineshifg.wealthwise`). The demo video shows both.
- **Feature that needs the scope (one line):** "Automatically import spending from bank alert and receipt emails into the user's on-device budget."
