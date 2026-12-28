# WealthWise: Play Console first release guide (step by step)

Me guide eka WealthWise app eka Google Play eke **palaweni parata** danna oni hama deyakma piliwelata kiyanawa.
Field walata danna oni values **English** walin dila thiyenawa: copy karala paste karanna.

> Checked against Google Play help pages on **14 Dec 2026**. Play Console eke button names / menu names
> idhahita wenas wenna puluwan. Mehema `(⚠ check)` kiyala thiyena than wala Google eke form eka
> wenas wela thiyennath puluwan, e nisa screen eke thiyena eka kiyawala balanna.

**Sampurna piliwela (overview)**

| # | Step | Kiyak welawa yanawada |
|---|---|---|
| 0 | Kalin karanna oni de (support email, privacy page, AAB) | 30 min |
| 1 | App eka create karanna | 5 min |
| 2 | Store listing (nama, description, images) | 30 min |
| 3 | Store settings (category, contact) | 5 min |
| 4 | App content (policy forms 10k vitara) | 1 hour |
| 5 | Closed testing track + 12 testers | 30 min |
| 6 | AAB upload karala closed test eka review ekata yawanna | 15 min + review 1-7 days |
| 7 | Gmail sign-in Play version ekata hadanna (SHA-1) | 10 min |
| 8 | Testers 12+ denek **14 days** continuously | 14 days |
| 9 | Apply for production | 15 min + review ~7 days |
| 10 | Production release + rollout | 15 min |

Play Console eke left side menu eka (2025 navigation eka) mehemai:
**Dashboard**, **Test and release** (Production, Testing, App bundle explorer, Setup → App signing),
**Monitor and improve** (Policy and programs → **App content**), **Grow users** (Store presence →
**Main store listing**, **Store settings**). Parana menu nam: *Release*, *Policy → App content*,
*Store presence*. Hoyaganna amaru nam, uda thiyena **search box** eke page eke nama type karanna.

---

## 0. Kalin karala thiyenna oni de

### 0.1 Public support email
Support email eka: `wealthwise.support.dm@gmail.com`. Eka dan `docs/index.html`, `docs/privacy.html`, `docs/terms.html` wala
dala thiyenawa. Play Console eke "support email" / "email address" ahana hama thanakatama meka danna.

### 0.2 Privacy policy page eka wada karanawada balanna
Phone eken me link eka open karanna:
`https://dineshifg.github.io/WealthWise/privacy.html`

- Page eka penawa nam hari.
- **404** nam: GitHub → repo → **Settings → Pages** → *Source: Deploy from a branch* → branch `main`,
  folder `/docs` → **Save**. Minute 2-3 kin aye balanna.

### 0.3 Signed AAB file eka
GitHub → **Actions → Release (Play Store AAB) → Run workflow** → version `1.0.0` → Run.
Iwara unama run eka open karala **Artifacts** walin download karanna:
- `wealthwise-release-aab-…` → unzip karama `app-release.aab` (meka thamai Play ekata upload karanne)
- `r8-mapping-…` → `mapping.txt` (crash reports kiyawanna)

### 0.4 Phone eken / computer eken download karaganna oni images
Repo eke `play-store/` folder eken (GitHub eke file eka open karala **Download raw file**):

| File | Upload karana than eka |
|---|---|
| `play-store/icon-512.png` | App icon (512 x 512) |
| `play-store/feature-graphic-1024x500.png` | Feature graphic (1024 x 500) |
| `play-store/screenshots/01-dashboard.png` … `06-settings.png` | Phone screenshots (6 ma) |

### 0.5 Developer account eka ready da
Play Console → **Dashboard** eke uda *"Verify your identity"*, *"Verify your contact phone number"*,
*"Verify access to an Android device"* wage red/yellow messages thiyenawa nam, ewa kalin iwara karanna.
(Android device verification ekata phone eke **Play Console app** eka install karala sign in wenna kiyai.)
Ewa iwara nathuwa app create karanna / publish karanna denne na.

---

## 1. App eka create karanna

**Screen:** Play Console home (*All apps*) → daku pase uda **Create app** button eka.

| Field | Danna oni deya |
|---|---|
| App name | `WealthWise - Budget Tracker` |
| Default language | `English (United States) – en-US` |
| App or game | **App** |
| Free or paid | **Free** (⚠ passe paid karanna be, ads thiyena nisa Free hari) |
| Declarations | *Developer Program Policies* ✔, *US export laws* ✔ (Play App Signing terms eka penawa nam ✔) |

**Create app** click karanna. Dan oyawa app eke **Dashboard** ekata yanawa. Eke *"Set up your app"*
kiyala list ekak penawa: e list eke thiyena hama ekakma pahala steps walin karanawa.

> App name eka max **30 characters**. `WealthWise - Budget Tracker` = 27.

---

## 2. Main store listing

**Screen:** left menu → **Grow users → Store presence → Main store listing**
(nathnam Dashboard eke *"Set up your store listing"* click karanna).

### 2.1 App details

**App name**
```
WealthWise - Budget Tracker
```

**Short description** (max 80 chars; me eka 77)
```
Turn bank alert emails into spending, budgets and monthly summaries. Private.
```

**Full description** (max 4000 chars)
```
WealthWise is a simple, private budget tracker that builds your spending list for you.

Connect your Gmail with read-only access and WealthWise finds your bank alerts, card transaction emails and receipts, reads the amount, currency, date and merchant, and sorts each payment into a category. No typing, no bank passwords.

WHAT YOU CAN DO
• See where your money goes this month on a clear dashboard
• Automatic spending import from bank and card alert emails
• Connect more than one Gmail inbox
• Monthly budgets for each category, with progress bars
• Budget alerts when you reach 80% and 100% of a budget
• Track cash too: add cash payments and keep a cash wallet (ATM withdrawals move money to cash, they are not counted twice)
• Monthly summary with category totals, top merchants and trends
• See how much you can spend each day after bills and savings
• Savings goals with progress and a monthly amount to save
• Reminders before bills and subscriptions are due
• Daily check-in and a weekly recap of your spending
• Works in any country: choose from more than 150 currencies
• Import transactions from a CSV file and export a CSV backup any time

PRIVATE BY DESIGN
• Your emails are read on your phone only. They are never sent to us or to any other server.
• WealthWise keeps only the transaction details it extracts (date, amount, currency, merchant, category and a short description), not your emails.
• Read-only Gmail access: the app cannot send, delete or change any email.
• Remove an inbox in Settings at any time to stop access and delete its data.
• No account to create. Everything is stored on your device.

ADS
WealthWise is free and shows ads from Google AdMob. Your emails and financial data are never used for ads. Watch one short video in Settings to remove ads for 24 hours.

Gmail is a trademark of Google LLC. WealthWise is not affiliated with Google or with any bank.
```

### 2.2 Graphics

| Field | File | Note |
|---|---|---|
| **App icon** | `play-store/icon-512.png` | 512 x 512 PNG, max 1 MB |
| **Feature graphic** | `play-store/feature-graphic-1024x500.png` | 1024 x 500, no transparency |
| Video | (hiswa thiyanna) | optional |
| **Phone screenshots** | `01-dashboard.png`, `02-spending.png`, `03-budgets.png`, `04-cash-payment.png`, `05-summary.png`, `06-settings.png` | **me order ekatama** upload karanna. 2-8 allowed; 4+ at 1080x1920 thiyena nisa "large format" recommendations walatath eligible |
| 7-inch / 10-inch tablet screenshots | (hiswa thiyanna) | phone-only app ekata optional |
| Chromebook / Android XR etc. | (hiswa) | optional |

Screenshot hama ekakatama **alt text** (description) ekak danna puluwan nam me ewa danna:

| File | Alt text |
|---|---|
| 01-dashboard.png | `Dashboard showing this month's spending by category` |
| 02-spending.png | `Spending list built automatically from bank alert emails` |
| 03-budgets.png | `Monthly budgets per category with progress bars` |
| 04-cash-payment.png | `Adding a cash payment to the cash wallet` |
| 05-summary.png | `Monthly summary with category totals and top merchants` |
| 06-settings.png | `Settings with connected Gmail inboxes and privacy options` |

Feature graphic alt text: `WealthWise budget tracker app`

Pahala **Save** click karanna.

---

## 3. Store settings

**Screen:** **Grow users → Store presence → Store settings**

| Field | Value |
|---|---|
| App or game | App |
| **Category** | `Finance` |
| Tags (Manage tags) | `Budgeting`, `Expense tracker`, `Personal finance` (list eke thiyena ewa witharai thoranna puluwan; ⚠ nam tikak wenas wenna puluwan) |
| **Email address** | `wealthwise.support.dm@gmail.com` |
| Phone number | hiswa thiyanna (optional, public wenawa) |
| **Website** | `https://dineshifg.github.io/WealthWise/` |
| External marketing | default eka thiyanna |

**Save**.

---

## 4. App content (policy declarations)

**Screen:** **Monitor and improve → Policy and programs → App content**
(nathnam Dashboard → *"Provide information about your app"* list eken ekin eka click karanna).

Me page eke *"To do"* list ekak thiyenawa. Hama ekakma **Start** → fill → **Save** karanna.
Iwara unama eka *"Completed"* tab ekata yanawa.

### 4.1 Privacy policy
```
https://dineshifg.github.io/WealthWise/privacy.html
```
(Step 0.2 eken page eka wada karanawada balala thiyenna oni.)

### 4.2 Ads
- *Does your app contain ads?* → **Yes, my app contains ads**

### 4.3 App access
Reviewers lata app eka test karanna puluwan widiya kiyanna oni.

- Choose: **All or some functionality in my app is restricted**
- **Add instructions** click karanna:

| Field | Value |
|---|---|
| Name | `Gmail sync (optional)` |
| Username | (⚠ pahala balanna) |
| Password | (⚠ pahala balanna) |
| Any other information | (pahala text eka) |

```
No login is needed to use WealthWise. All main features work without signing in:
- Spending tab: tap + to add a cash payment.
- Plan tab: add a monthly budget, a savings goal and a bill.
- Summary tab: see the monthly summary.
- Settings > Import CSV: import transactions from a CSV file.

Gmail sync is optional. In Settings > Email accounts > Connect Gmail, the user signs in with Google and grants read-only Gmail access (gmail.readonly). The app then searches only for bank and card transaction emails and reads them on the device. Nothing is sent to our servers (there are none).

Our Google Cloud project is still in Google's OAuth verification, so only approved test accounts can connect Gmail. Please use the test account above to try Gmail sync. It contains sample bank alert emails.
```

**Test account (recommend karanawa, ⚠ oyata hadanna oni):**
1. Aluth Gmail ekak hadanna, udaharanata `wealthwise.review@gmail.com` (2-Step Verification **OFF**
   karanna, nathnam reviewer ta login wenna be).
2. E Gmail ekata sample bank alert emails 3-4k forward karanna (oyage real amounts nathi ewa).
3. Google Cloud Console → **Google Auth Platform → Audience → Test users → Add users** → e email eka add karanna.
4. Upara table eke Username / Password walata e details danna.

Test account ekak hadanna bari nam, Username/Password hiswa thiyala, text eke antima paragraph eka
*"Gmail sync can't be tested by reviewers until verification is finished; all other features work without it."*
kiyala wenas karanna. (⚠ Ehema dunnoth sometimes reviewers "credentials missing" kiyala reject karanawa,
e nisa test account eka hodai.)

### 4.4 Content rating
**Start questionnaire** click karanna (IARC questionnaire eka).

| Question | Answer |
|---|---|
| Email address | `wealthwise.support.dm@gmail.com` |
| Category | **All Other App Types** (⚠ list eke "Utility, Productivity, Communication, or Other" wage ekak thiyenawa nam eka) |
| Violence / blood / fear | **No** (hama ekatama) |
| Sexuality / nudity | **No** |
| Language (swearing) | **No** |
| Controlled substances (drugs, alcohol, tobacco) | **No** |
| Crude humor | **No** |
| Gambling / simulated gambling / real-money gambling | **No** (app eka raffle emails kiyawanawa witharai, gambling karanna denne na) |
| Users can interact or exchange content with each other | **No** |
| Shares user's current physical location with other users | **No** |
| Allows users to purchase digital goods | **No** |
| Web browser / search engine | **No** |
| Is the app primarily a news or educational app | **No** |
| Promotes / contains miscellaneous restricted content | **No** |

**Save → Next → Submit**. Rating eka **Everyone / PEGI 3 / 3+** wage ekak enna oni.

### 4.5 Target audience and content
| Question | Answer |
|---|---|
| Target age groups | **18 and over** witharak ✔ (anith ewa untick) |
| Could your store listing unintentionally appeal to children? | **No** |

**Next → Save**.

### 4.6 Data safety
**Screen:** App content → **Data safety → Start**. Page 5k thiyenawa.

**Page 1: Overview** → **Next**

**Page 2: Data collection and security**

| Question | Answer |
|---|---|
| Does your app collect or share any of the required user data types? | **Yes** |
| Is all of the user data collected by your app encrypted in transit? | **Yes** |
| Which of the following methods of account creation does your app support? | **My app does not allow users to create an account** (⚠ Gmail connect eka Google account ekak, app account ekak nemei. Form eka Google sign-in gana wenama ahuwoth, "OAuth" / "Sign in with Google" thoranna) |
| Do you provide a way for users to request that their data is deleted? | **No** (⚠ optional question; data okkoma phone eke, Settings eken / uninstall karala makanna puluwan) |
| Independent security review | hiswa thiyanna |

**Page 3: Data types** (me 4 witharai tick karanne; okkoma enne AdMob SDK eken)

| Category | Tick karana data type |
|---|---|
| Location | ✔ **Approximate location** |
| App activity | ✔ **App interactions** |
| App info and performance | ✔ **Crash logs**, ✔ **Diagnostics** |
| Device or other IDs | ✔ **Device or other IDs** |

Anith hama ekakma (Personal info, Financial info, Messages, Photos, Contacts…) **untick**.

> Gmail emails saha transactions phone eke witharai process wenne, kisima server ekakata yawanne na.
> Google eke definition eka anuwa ehema data eka "collected" nemei, e nisa Messages / Financial info tick karanne na.
> (⚠ Gmail OAuth verification reviewers "why not declared?" kiyala ahuwoth, privacy policy eke
> section 3-4 pennanna. Extra safe wenna oni nam `PLAY_STORE.md` eke thiyena optional rows dannath puluwan.)

**Page 4: Data usage and handling** — data type ekin eka **Start** / arrow click karala:

| Data type | Collected | Shared | Processed ephemerally? | Required or optional | Purposes (collected AND shared, dekatama) |
|---|---|---|---|---|---|
| Approximate location | ✔ | ✔ | No | **Data collection is required** | Advertising or marketing; Fraud prevention, security, and compliance |
| App interactions | ✔ | ✔ | No | Required | Advertising or marketing; Analytics; Fraud prevention, security, and compliance |
| Crash logs | ✔ | ✔ | No | Required | Analytics; Fraud prevention, security, and compliance |
| Diagnostics | ✔ | ✔ | No | Required | Analytics; Fraud prevention, security, and compliance |
| Device or other IDs | ✔ | ✔ | No | Required | Advertising or marketing; Analytics; Fraud prevention, security, and compliance |

**Page 5: Preview** → hari da balala **Submit**.

Source: Google eke AdMob page *"Google Play data disclosure"* eke Mobile Ads SDK ekata me data types 4 thamai kiyanne.

### 4.7 Advertising ID
| Question | Answer |
|---|---|
| Does your app use advertising ID? | **Yes** |
| Purposes | ✔ **Advertising or marketing**, ✔ **Analytics**, ✔ **Fraud prevention, security, and compliance** |

(Mobile Ads SDK eka `AD_ID` permission eka automatically add karanawa. Meka "No" dunnoth AAB upload
karaddi error ekak enawa.)

### 4.8 Government apps
- *Is your app developed by or on behalf of a government?* → **No**

### 4.9 Financial features
- **My app doesn't provide any financial features** ✔ → **Save**

> WealthWise loans, payments, money transfer, banking, crypto, trading, credit monitoring, financial
> advice kisima ekak denne na; viyadam track karanawa witharai.
> ⚠ Google eka passe "inaccurate" kiyala email ekak ewwoth: form eka aye open karala
> **Support services → Other** thorala `Personal budgeting and expense tracking. No loans, payments, transfers or financial advice.` kiyala danna.

### 4.10 Health apps
- **My app doesn't provide any health features** ✔ → **Save**

### 4.11 News apps (penawa nam)
- *Is your app a news app?* → **No**

### 4.12 Anith ewa
"To do" list eke thawa monawa hari thiyenawa nam (udaharanata *COVID-19*, *Photo and video permissions*,
*Foreground service*, *Exact alarms*): WealthWise ekata ewa adala na, eth form eka thiyenawa nam
**No / doesn't use** thorala Save karanna. Ahanna amaru deyak awoth screenshot ekak mata ewanna.

---

## 5. Closed testing track saha testers

> **Rule eka (13 Nov 2023 ta passe hadapu personal accounts):** production ekata apply karanna kalin
> closed test ekak run karanna oni, **at least 12 testers** **14 days continuously** opted-in wela inna oni.
> Kenek opt-out wela aye join unoth eyage 14 days aluthen patan gannawa.
> E nisa **15-20 denek** add karanna (kawuru hari athaarala giyath 12 adu wenne na).

### 5.1 Tester list eka hadanna
**Screen:** **Test and release → Testing → Closed testing** → default track eka **Closed testing - Alpha**
→ **Manage track** → **Testers** tab.

1. *Select testers* → **Email lists** → **Create email list**.
2. List name: `WealthWise testers`
3. Testers la Gmail addresses (Google account emails) comma walin, nathnam CSV file ekak upload karanna.
   - Yaluwo, family, office wala aya: Android phone thiyena aya witharai.
   - Oyage email ekath add karanna (eth oyath ganan karannath puluwan, eth 12 ta wadiya thiyaganna).
4. **Save changes** → list eka ✔ karala **Save**.
5. *Feedback URL or email address*: `wealthwise.support.dm@gmail.com`

(Google Group ekak use karannath puluwan: groups.google.com eke group ekak hadala, e group email eka
"Google Groups" option eken add karanna. Testers lata group ekata join wenna kiyanna. Email list eka simple.)

### 5.2 Countries
**Manage track → Countries / regions** tab → **Add countries / regions** →
`United Arab Emirates`, `Sri Lanka` (testers inna rata okkoma) → **Save**.

### 5.3 Testers Gmail sync use karanna nam (wadagath)
Google Cloud project eka thama **Testing** mode eke nisa, testers la Gmail connect karanna nam
Google Cloud Console → **Google Auth Platform → Audience → Test users → Add users** eke
**hama tester kenekgema email ekama** add karanna (max 100). Nathnam eyata "Access blocked" kiyala enawa.

---

## 6. Palaweni release eka (closed test ekata)

**Screen:** **Test and release → Testing → Closed testing → Closed testing - Alpha** → **Create new release**
(nathnam *Edit release*).

1. **App signing**: palaweni parata *"Play App Signing"* gana ahuwoth **Continue / Use Google-generated key**
   (default eka). Meka hari.
2. **App bundles → Upload** → step 0.3 eke `app-release.aab` thoranna. Upload wela version eka penawa
   (`1.0.0`, version code 100+).
3. **Release name**: auto (`101 (1.0.0)` wage) thiyanna, nathnam `1.0.0`.
4. **Release notes**:
```
<en-US>
First test release of WealthWise.
- Automatic spending import from Gmail bank alerts (read-only)
- Monthly budgets with 80% and 100% alerts
- Cash payments and cash wallet
- Monthly summary, CSV import and export
Please use the app for a few days and send feedback to our support email.
</en-US>
```
5. **Next** → *Review release* page eke errors (red) thiyenawa nam ewa fix karanna. Warnings (yellow)
   godak welawata ok (udaharanata "no deobfuscation file", eka 6.1 eken hadanawa).
6. **Save** → **Go to overview / Publishing overview** → **Send changes for review** →
   **Send for review**.

Review eka palaweni parata **dawas kihipayak (sometimes 7 dk)** yanna puluwan. Approve unama email ekak enawa.

### 6.1 mapping.txt upload (crash reports walata)
**Test and release → App bundle explorer** → version eka → **Downloads** tab →
*ReTrace mapping file* → **Upload** → `mapping.txt`.

### 6.2 Testers la opt-in link eka
Review approve unata passe: **Closed testing - Alpha → Manage track → Testers** tab eke pahala
**"Join on the web"** / **Copy link** (`https://play.google.com/apps/testing/app.wealthwise`).

Testers lata yawana message eka (WhatsApp):
```
Hi! I'm testing my new budget app WealthWise on Google Play. Can you help?
1. Open this link on your Android phone, signed in with the Gmail I added: https://play.google.com/apps/testing/app.wealthwise
2. Tap "Become a tester", then "Download it on Google Play" and install.
3. Please keep the app installed and open it a few times over the next 14 days (add a cash payment, a budget).
Don't leave the test program for 14 days, please. Thank you!
```

---

## 7. Gmail sign-in Play version ekata hadanna (SHA-1)

Play eka app eka Google eke key eken re-sign karana nisa, Play eken install karapu app eke SHA-1 wenas.
Meka nokaloth Play version eke **"Connect Gmail" fail wenawa**.

1. **Test and release → Setup → App signing** (nathnam *App integrity → App signing*) →
   **App signing key certificate** → **SHA-1** copy karanna.
2. Google Cloud Console → **APIs & Services → Credentials → Create credentials → OAuth client ID** →
   Application type **Android** → Name `WealthWise Play` → Package name `app.wealthwise` →
   SHA-1 paste karanna → **Create**.
3. Parana debug client eka (`C7:B0:86:…:2B`) makanna epa.

Passe tester kenekge phone eken Play version eka install karala Gmail connect wenawada balanna.

---

## 8. Dawas 14 test eka

- **Dashboard** eke closed testing card eke *"X testers opted in"* saha *"X days"* penawa. Dawasakata
  sarayak balanna.
- Testers lagen feedback ahala liyala thiyaganna (WhatsApp messages, Play eke private feedback):
  production application eke ahanawa.
- Bug ekak hambunoth fix karala aluth AAB ekak (version code eka auto wadi wenawa) **same closed track ekata**
  upload karanna. Eken 14 days reset wenne **na**.
- **Pre-launch report** (Monitor and improve → Pre-launch report) eke crashes thiyenawada balanna.

---

## 9. Apply for production (dawas 14 iwara unama)

**Screen:** **Dashboard** → *"Apply for production"* card → **Apply**.
(12+ testers 14 days complete wenakan button eka disable.)

Questions walata draft answers (oyage athdakeem anuwa wenas karanna):

**About your closed test**
- *How easy was it to recruit testers?* → `Easy. I invited friends, family and colleagues in the UAE and Sri Lanka who track their spending.` (Easy / Neutral / Difficult wage options thiyenawa nam ekak thoranna)
- *How did testers use the app / did they use all features?*
```
Testers added cash payments, created monthly budgets, checked the monthly summary and received budget alerts. Testers who were added as OAuth test users also connected Gmail and synced bank alert emails. Most used the app several times a week during the 14 days.
```
- *Summary of feedback and how you collected it:*
```
Feedback was collected through Google Play private feedback and direct messages. Testers liked the automatic import from bank emails and the cash wallet. Requests included more bank email formats and clearer category names. Reported issues were fixed in later test builds.
```

**About your app**
- *Intended audience:* `Adults (18+) who want to track their personal spending and budgets, especially people who receive bank alert emails or track cash, in any country.`
- *How does your app provide value?*
```
WealthWise builds a spending list automatically from bank and card alert emails, so users don't have to type every payment. It adds monthly budgets with alerts, a cash wallet and monthly summaries. All email processing happens on the device and no data is sent to our servers.
```
- *Expected installs in the first year:* `0 - 10,000` (wage range ekak thoranna)

**About your production readiness**
- *What changes did you make based on the test?* → test eke ethi karapu fixes liyanna (udaharanata `Added more bank email formats, fixed …, improved …`).
- *How did you decide the app is ready?*
```
All core features were used by testers for 14 days without open crashes in the pre-launch report and Android vitals. All reported bugs are fixed and the policy declarations are complete.
```

**Submit**. Review eka **usually 7 days or less**. Approve unama email ekak enawa saha **Production** unlock wenawa.

> Reject unoth: email eke kiyana karanawa fix karala, test eka thawa dawas kihipayak continue karala aye apply karanna puluwan.

---

## 10. Production release

**Screen:** **Test and release → Production**.

1. **Countries / regions** tab → **Add countries / regions** → rata thoranna (palaweniyata
   `United Arab Emirates`, `Sri Lanka`, `India`, … nathnam *All countries*) → **Save**.
2. **Create new release** → **Add from library** → closed test eke AAB eka thoranna (aluthen upload karanna oni na).
3. Release notes:
```
<en-US>
WealthWise 1.0: track spending from your bank alert emails, set monthly budgets, track cash and see monthly summaries. Private: your emails are read on your phone only.
</en-US>
```
4. **Next** → **Staged rollout**: palaweni release eka nisa **100%** hari (users nathi nisa). Bayayi nam `20%` dala dawas 2-3 kin wadi karanna.
5. **Save** → **Publishing overview** → **Send changes for review**. Review: paya kihipayak - dawas kihipayak.
6. Approve unama Play Store eke `https://play.google.com/store/apps/details?id=app.wealthwise` link eken app eka penawa.

---

## 11. Production ekata kalin / passe mathaka thiyaganna

1. **Gmail verification:** Google Cloud project eka Testing mode eke thiyena kan, **test users list eke nathi
   kisima user kenekta Gmail connect karanna be** (anith features wada). Public users lata Gmail sync
   denna nam `google-verification/README.md` eke thiyena OAuth verification (gmail.readonly) iwara karanna
   oni. Meka production release ekata kalin patan ganna.
2. **AdMob link:** AdMob → Apps → WealthWise → **App settings → Add app store details** → Google Play eke
   app eka search karala link karanna (Play eke live unata passe). Link nokaloth ads limited wenawa.
3. **app-ads.txt:** AdMob eka `app-ads.txt` file eka developer website eke **domain root** eke thiyenna kiyanawa
   (`https://<domain>/app-ads.txt`). `dineshifg.github.io/WealthWise/` root nemei, e nisa custom domain ekak
   gaththama eka hadanna puluwan. (⚠ nathath ads pennanawa, eth revenue tikak adu wenna puluwan.)
4. Hama aluth release ekakatama: GitHub Release workflow eke `versionName` wadi karanna (`1.0.1`…).

---

### Sources (14 Dec 2026)
- App testing requirements for new personal developer accounts: https://support.google.com/googleplay/android-developer/answer/14151465
- Preview assets (icon, feature graphic, screenshots): https://support.google.com/googleplay/android-developer/answer/9866151
- Financial features declaration: https://support.google.com/googleplay/android-developer/answer/13849271
- Health apps declaration: https://support.google.com/googleplay/android-developer/answer/14738291
- AdMob, Google Play data disclosure: https://developers.google.com/admob/android/privacy/play-data-disclosure
