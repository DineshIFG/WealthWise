# Google OAuth verification for WealthWise (gmail.readonly)

To let people other than you connect Gmail, Google must verify the app, because `gmail.readonly` is a **restricted** scope. This folder has everything to submit; the steps marked **YOU** need your own accounts and can only be done by you.

Files here:

| File | Use |
|---|---|
| `../docs/` | Homepage, privacy policy and terms, ready for GitHub Pages |
| `scope-justification.md` | Text to paste into the Data Access / verification form |
| `demo-video-script.md` | Shot list for the YouTube demo video |
| `logo-120.png` | 120×120 logo for the consent screen |

Checked against Google's pages on 10 Dec 2026 (links at the end). Google changes these often, so read the console's own text when you submit.

---

## 0. Know the options first

| Option | Who can use it | Cost / limits |
|---|---|---|
| Stay in **Testing** (what you have now) | Up to 100 test users you add by email | Free. Each user sees the "Google hasn't verified this app" screen, and sign-in expires regularly so they must reconnect (in Testing, refresh tokens last about 7 days). |
| **In production, unverified** | Anyone, but a lifetime cap of 100 new users for the project | Scary warning screen; the cap can't be reset. Not good for real users. |
| **In production, verified** (this guide) | Anyone | Free from Google; ~6 weeks review estimate; a paid security assessment only if Google decides you need one (see step 9). Re-verify every 12 months. |

---

## 1. Get a domain — **YOU**

Google needs a homepage and privacy policy on a domain you own, verified in Google Search Console.

- Buy a cheap domain (about USD 10–15 a year at Cloudflare, Namecheap, Porkbun…), e.g. something like `wealthwise-app.com`.
- A free `dineshifg.github.io` address *might* work, but developers report Google showing "Domain not found" for github.io subdomains, so a real domain is the safe choice.

## 2. Publish the website (GitHub Pages)

Done by Claude: `docs/index.html`, `docs/privacy.html`, `docs/terms.html`.

**YOU:**
1. Replace every `{{SUPPORT_EMAIL}}` in `docs/*.html` with the support email you want public (a new Gmail like `wealthwise.support@gmail.com` is fine). Or tell Claude the address and it will do it.
2. GitHub repo → **Settings → Pages** → Source: *Deploy from a branch*, Branch `main`, folder `/docs` → Save.
3. Same page → **Custom domain**: enter your domain. At your domain registrar add the DNS records GitHub shows (for an apex domain: four `A` records to 185.199.108.153 / .109.153 / .110.153 / .111.153, and `www` `CNAME` to `dineshifg.github.io`). Tick **Enforce HTTPS** once available.
4. Check that `https://<domain>/`, `/privacy.html` and `/terms.html` open without login.

Note: GitHub Pages on a free account needs a **public** repo. If the repo is private, either make a separate small public repo with just the `docs/` folder, or use Cloudflare Pages / Netlify (free) pointing at this folder.

## 3. Verify the domain in Search Console — **YOU**

1. Open https://search.google.com/search-console with the **same Google account that owns the Cloud project**.
2. Add property → **Domain** (not URL prefix) → enter your domain.
3. Copy the `TXT` record, add it at your registrar's DNS, wait a few minutes, click **Verify**.

## 4. Production OAuth clients

**Android — YOU (with Claude's help):**
- The current debug key `app/wealthwise-debug.jks` is committed to the repo, so anyone can sign an app as you. For release, create a **new private release keystore** (never commit it), or use **Google Play App Signing**.
- Google Auth Platform → **Clients → Create client → Android**: package `app.wealthwise`, SHA-1 of the release key (if using Play, copy the *App signing key* SHA-1 from Play Console → App integrity).

**iOS — YOU + one code change by Claude:**
- Create an **iOS** client with bundle ID `com.dineshifg.wealthwise` (add the App Store ID later if you publish there).
- Today the iPhone app asks the user to paste a client ID in Settings. For public users the app must ship with **your** client ID built in. Ask Claude to make that change once you have the iOS client ID.

Keep the old test clients only if you still need them; every client listed for the scope must appear in the demo video.

## 5. Branding page — **YOU** (Google Auth Platform → Branding)

| Field | Value |
|---|---|
| App name | `WealthWise` (must match the name in the app and on the homepage) |
| User support email | your support email |
| App logo | `google-verification/logo-120.png` (uploading a logo itself triggers brand review) |
| App home page | `https://<domain>/` |
| Privacy policy | `https://<domain>/privacy.html` |
| Terms of service | `https://<domain>/terms.html` |
| Authorized domains | `<domain>` |
| Developer contact email | your email (Google sends review mail here; watch it) |

## 6. Data Access page — **YOU**

1. **Add or remove scopes** → add `https://www.googleapis.com/auth/gmail.readonly`. Remove anything else not used.
2. Paste the justification from `scope-justification.md`.
3. Paste the YouTube link of the demo video (step 7).

## 7. Record the demo video — **YOU**

Follow `demo-video-script.md`. Upload to YouTube as **Unlisted**, in English. Must show: consent screen with the app name, the OAuth client ID in the browser address bar, the app using Gmail data, and both Android and iOS clients.

## 8. Submit — **YOU**

Google Auth Platform → **Audience** → **Publish app** (move to *In production*) → **Verification Center** → *Prepare for verification* → check every page → **Submit**.

What happens next:
- **Brand verification**: about 2–3 business days.
- **Restricted scope review**: Google's estimate is about 6 weeks, longer if you reply slowly.
- A Google reviewer emails the developer contact address with questions. Reply in the **same email thread**, short and specific. Most delays come from missing items (privacy policy wording, video not showing client ID, domain mismatch).

## 9. Security assessment (CASA) — likely not needed, be ready if asked

Google's restricted-scope page says: *"If you store or transmit restricted scope data on servers, then you need to complete a security assessment."* WealthWise has **no server**: Gmail data goes from Google straight to the phone and stays there. So the assessment should not apply, and your submission should say this clearly (it's in `scope-justification.md`). Google has not published a formal on-device exemption, so the final decision is the reviewer's.

If Google still asks for one:
- It is the **CASA** (Cloud Application Security Assessment) from the App Defense Alliance, done by a Google-authorised lab. Google assigns the level (AL1/AL2; often called Tier 2 / Tier 3). Tier 2 = you run a scan / fill in a self-assessment and the lab validates it.
- **Cost:** you pay the lab, not Google. Third-party price lists (2024 figures) show TAC Security from about **USD 540** (basic) up to ~1,800; other labs ~USD 800–1,500+. Ask for a current quote.
- **Time:** roughly 1–4 weeks with the lab.
- **Every year:** the assessment and re-verification must be repeated at least every 12 months.

## 10. After approval

- The "unverified app" warning disappears and the 100-user cap is lifted.
- Google emails you each year to re-verify. Keep the owner and contact emails up to date.
- If you add a new restricted scope or change how data is used, update the privacy policy first and re-submit.
- For Google Play, also fill in the **Data safety** form to match the privacy policy (data processed on device, not collected or shared).

---

## Who does what

| Step | Claude (done in this PR or on request) | YOU |
|---|---|---|
| Website, privacy policy, terms | ✅ written | Fill in support email, turn on Pages |
| Domain + Search Console | | Buy domain, add DNS records, verify |
| OAuth clients | Built-in iOS client ID change, release signing setup | Create release key / clients in Cloud Console |
| Scope justification text | ✅ written | Paste into console |
| Demo video | ✅ script | Record and upload |
| Submit + answer reviewer emails | Can draft replies | Submit, reply |
| CASA (only if asked) | Help with the questionnaire | Pay and work with the lab |

## Sources

- Restricted scope verification: https://developers.google.com/identity/protocols/oauth2/production-readiness/restricted-scope-verification
- Security assessment: https://support.google.com/cloud/answer/13465431
- OAuth verification FAQ (timelines, 100-user cap): https://support.google.com/cloud/answer/13463817
- Google API Services User Data Policy: https://developers.google.com/terms/api-services-user-data-policy
- github.io "Domain not found" report: https://discuss.google.dev/t/google-oauth-domain-not-found-for-verified-github-pages-domain/404025
- CASA lab pricing (third-party, 2024): https://switchlabs.dev/post/casa-tier-2-tier-3-security-review-providers-pricing-and-the-cheapest-option
