# WealthWise ads plan (AdMob, Android)

Goal: earn as much as possible from ads **without** risking the AdMob account, the Play listing or the
Gmail (restricted scope) verification. Every rule below is already built into the app
(`app/src/main/java/app/wealthwise/ads/`).

## 1. Ad units to create in AdMob

AdMob → **Apps → Add app** → Android, "Yes, it's on Google Play" if listed (or add it now and link
later) → app name **WealthWise**. Then **Ad units → Add ad unit** for each row. Use these exact names;
the same names are the keys in `admob.properties`.

| # | Ad unit name (AdMob) | Format to choose | Where it shows | When |
|---|---|---|---|---|
| 1 | `ww_home_banner` | Banner | Home tab, between "By category" and "Recent" | Only when there is data (never on the first-launch welcome screen) |
| 2 | `ww_budgets_banner` | Banner | Plan tab, under the last budget, goal or bill card | Only when that list has at least one item |
| 3 | `ww_summary_banner` | Banner | Summary tab, between "Categories" and "Top merchants" | When the month has spending |
| 4 | `ww_spending_native` | Native advanced | Spending list, after the 5th transaction | When the list has 3+ rows |
| 5 | `ww_budget_saved_interstitial` | Interstitial | Full screen, right after a **new** budget is saved | Caps below |
| 6 | `ww_payment_saved_interstitial` | Interstitial | Full screen, after a cash payment / "Add cash" is saved | Every 2nd save + caps below |
| 7 | `ww_summary_open_interstitial` | Interstitial | Full screen, after the last page of the weekly recap, once it is closed (the unit keeps its old AdMob name) | Caps below |
| 8 | `ww_app_open` | App open | Full screen, when the user comes back to the app | After 30+ s away, max once per hour + caps below |
| 9 | `ww_rewarded_ad_free` | Rewarded | Settings → Ads → "Watch a short video: no ads for 24 hours" | Only when the user taps it |

Format settings in AdMob (when creating each unit):
- Banners: leave **Automatic refresh = Google optimized** (on).
- Interstitial and app open: allow **Image + video** (video earns more). Turn on **Frequency capping**
  in AdMob too as a safety net: interstitials **1 per 3 minutes, 8 per day per user**.
- Native: allow **Image and video**.
- Rewarded: reward amount `1`, reward item `ad_free_day` (the app ignores the value; it always gives 24 h).

After creating them, send the **App ID** (has a `~`) and the 9 **ad unit IDs** (have a `/`). They go
in `admob.properties` at the repo root. They are not secret (every installed app contains them).

## 2. Why earnings should be good

Rough order of what pays most per view: **rewarded > interstitial > app open > native > banner**.
- Three interstitial placements at natural breaks (after finishing a task) plus an
  app open ad give most of the revenue. A shared cap keeps them from becoming annoying, which is what
  makes people uninstall or leave 1-star reviews (lost users earn nothing).
- Native in the Spending list gets far more attention and clicks than a banner at the same spot.
- Inline adaptive banners let Google choose taller, better-paying sizes (up to 250 dp) where the
  layout allows.
- Rewarded "24 hours without ads" pays the highest rate and people choose it themselves, so it does
  not cost goodwill. One rewarded view usually earns more than a day of that user's banners.
- Each placement has its own ad unit, so AdMob reports show which one earns, and you can turn a weak
  one off (leave it empty in `admob.properties`) without a code change.
- Later, when there are daily users: turn on **AdMob mediation / bidding** (e.g. Meta Audience
  Network, AppLovin, Unity) so more networks compete for each slot. That is the single biggest
  revenue increase for a running app, and needs no change in the placements.

## 3. Frequency rules (built into the app)

Shared by **all full-screen ads** (interstitials + app open):
- **None in the first 24 hours after install.** First impressions decide whether people keep the app.
- **At least 3 minutes** between any two full-screen ads.
- **At most 8 a day.**
- Never while another full-screen ad is showing; never in the 24 h ad-free time after a rewarded ad.

Per placement:
- Budget saved: only for a **new** budget, after the dialog has closed and the budget is saved.
- Payment saved: every **2nd** saved payment / cash top-up, after the dialog closed.
- Weekly recap: only after the user taps **Done** on the last page, never when they close it early.
- Never when changing tabs: Google Play forbids full-screen ads that appear when the user has chosen to do something else.
- App open: only on returning after **30+ seconds** away, at most **once an hour**, never on cold
  start, never when coming back from tapping an ad, never on the **Settings** tab (that is where the
  Gmail sign-in, Google consent screen and file pickers return to).

## 4. What is never done (policy safety)

- **No ads during Gmail sign-in, Google's consent screen, the account picker, CSV import/export file
  pickers, or the ad-consent form.** Settings has no ads (only the opt-in rewarded button).
- **No ads on first launch**: the empty welcome screen has none, and no full-screen ads for 24 h.
- **No accidental-click placements**: no ad next to the bottom navigation bar or the + button (lists
  have extra bottom padding), no ad directly under buttons, every inline ad is labelled "Ad" with
  space around it, no full-screen ad before or in the middle of an action, only after it finished.
- **No ads that look like app content**: the native ad has an "Ad" badge, AdChoices icon and its own
  card.
- **No Gmail or financial data in ads.** Every ad request is a plain `AdRequest` with no keywords,
  content URL or extras. Nothing from emails, transactions, budgets or categories reaches the ads SDK.
  This is required by Google's API Services User Data Policy (Limited Use) for the `gmail.readonly`
  scope, and it is written in the privacy policy.
- **Ad content rating** limited to Teen (`MAX_AD_CONTENT_RATING_T`). In AdMob → **Blocking controls**
  also consider blocking the sensitive categories **Gambling & betting** and **Get rich quick**
  (a budgeting app should not push those), and turning on **"Dating"** blocking. Blocking a few
  categories costs very little revenue.
- **Consent**: Google's UMP form asks for consent where the law requires it (EEA, UK, Switzerland,
  some US states) before any ad is requested, and Settings shows **Ad privacy choices** there so
  users can change it.

## 5. Test ads vs real ads (important)

- **Debug builds always use Google's official test ad units**, whatever is in `admob.properties`.
  Tap them as much as you like.
- **Release builds (Play Store) show real ads** from your IDs in `admob.properties`.
- **Never tap or keep reloading your own real ads.** AdMob treats that as invalid traffic and can
  limit ad serving or close the account, with the earnings taken back. That is why development uses
  test ads. If you use the Play Store version on your own phone, add your phone to
  `admob.test_device_ids` (and in AdMob → Settings → Test devices). Its ID is printed in logcat the
  first time an ad loads: `Use RequestConfiguration.Builder().setTestDeviceIds(...)`.
- Don't ask friends or testers to click ads either.

## 6. Setup checklist

1. [ ] AdMob: add the app, create the 9 ad units above, send the IDs (they go in `admob.properties`).
2. [ ] AdMob → **Privacy & messaging → European regulations → Create message** (GDPR consent) and
       publish it for WealthWise. Also create the **US state regulations** message. Without them
       the UMP form has nothing to show and EEA users get only limited ads.
3. [ ] **app-ads.txt**: AdMob → Apps → WealthWise → app-ads.txt shows one line
       (`google.com, pub-XXXXXXXXXXXXXXXX, DIRECT, f08c47fec0942fa0`). Put it in `docs/app-ads.txt`
       so it is served at the root of the developer website listed in Play Console. With GitHub Pages
       on `dineshifg.github.io/WealthWise` it is **not** at the domain root, so this needs the custom
       domain (or a `dineshifg.github.io` user site). Ads work without it, but some buyers pay less.
4. [ ] Play Console → App content → **Ads: Yes, my app contains ads.**
5. [ ] Play Console → App content → **Advertising ID**: Yes, used for **Advertising or marketing**.
       (The ads SDK adds the `AD_ID` permission automatically.)
6. [ ] Play Console → **Data safety**: see `PLAY_STORE.md` (updated for ads).
7. [ ] Link the AdMob app to the Play listing once the app is published (AdMob → App settings).
8. [ ] Payments: AdMob → Payments, add address, tax info and bank. First payment after the
       balance passes the threshold.
