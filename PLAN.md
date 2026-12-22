# Tracksss: Plan

An Android app that records every debit and credit by itself, shows where the money went,
and keeps track of money lent, borrowed and split with friends.

**Why:** expense trackers fail because typing in every payment is a chore. The bank already
sends an alert for each payment, so the app reads those alerts instead.

**Success looks like:** after a normal week, nearly every payment is already in the app, and the
only work done was a few taps on things an alert can't know (a split, a loan, a new merchant).

---

## 1. Goals and non-goals

### Goals
- Detect debits and credits automatically from bank SMS, then from app notifications.
- Load past transactions from old bank SMS on first launch.
- Categorise spending automatically, and remember every correction.
- Offer **Split**, **Lent** and **OK** on a notification as soon as a payment is detected.
- Track what each person owes you and what you owe them, with part payments.
- Keep totals honest: loans, repayments and transfers between own accounts are not spending.

### Non-goals (v1)
- Budgets, bill reminders, investments, multiple currencies.
- Messaging friends or requesting money from them. Only you see the splits.
- Moving money. The app only reads and records.
- iPhone, cloud sync, Play Store release.
- Email alerts. If the bank turns out to send only email, revisit this before M2.

### What would make this a failure even if it works
- It needs daily upkeep.
- Totals are wrong because of duplicates or missed payments, so they can't be trusted.
- Financial data leaves the phone.

---

## 2. How payments are detected

### Approaches considered
| Approach | Strength | Weakness |
|---|---|---|
| A. Bank SMS only | Reliable; includes past transactions | Misses payments with no SMS |
| B. App notifications only | Catches payments with no SMS | No history; wording changes with app updates |
| **C. Both (chosen)** | Misses the fewest payments | The same payment can arrive twice, so duplicates must be merged |

**Decision: C, with SMS first (M2) and notifications later (M6).** The app is useful after the SMS
step alone.

### The flow
```
SMS received ───┐
Old SMS inbox ──┼─> Filter ─> Parse ─> Merge duplicates ─> Categorise ─> Save ─> Notify
Notifications ──┘     │         │                                               [Split][Lent][OK]
                      │         └─ not understood ─> "Needs review" list
                      └─ OTP, offer, reminder ─> ignored, text not stored
```

### Filter
Keep an alert only if it has an amount **and** a word showing money already moved (debited,
credited, spent, paid, received, withdrawn). Drop OTPs, offers, payment requests, due-date
reminders, failed or declined payments, and balance-only messages.

### Parse
- Bank-specific patterns run first, then a general pattern for unknown banks.
- Output: amount, direction, time, account ending, merchant or person, reference number, confidence.
- If the amount or direction is unclear, the alert goes to **Needs review**. Never guess either one.
- Bank patterns are data plus tests, so adding a bank doesn't change the engine.

### Merge duplicates
1. Same reference number, amount and direction within 3 days: same payment, merge.
2. No shared reference, but same amount and direction from **different sources** within 10 minutes:
   merge, and keep the better merchant name.
3. Two alerts with **different** reference numbers: always separate payments.
4. Anything else that looks similar: keep both and ask "Is this the same payment?"

A merge keeps links to both alerts, so it can be undone.

### Never miss one
Phones sometimes stop background apps. The app therefore also scans the SMS inbox for anything new
each time it opens and on a periodic background job. Processing the same SMS twice must have no effect.

---

## 3. What the user sees

### After a payment
```
Paid 1,200 to Pizza Hut · Food
[ Split ]   [ Lent ]   [ OK ]
```
For money received from someone who owes you:
```
Received 400 from Ravi. Is this a repayment?
[ Yes ]   [ No ]
```

### Home
```
December      Spent 18,450   Received 40,000
Food     6,200  ██████
Travel   3,100  ███
Bills    5,000  █████

You will get 1,500      You owe 800
Needs review (2)

Today
  Swiggy          -320   Food
  Metro card      -200   Travel
```

### Split
```
Split 1,200 between
[x] You      400
[x] Ravi     400
[x] Priya    400
[+ Add person]
Equal  |  Custom amounts        [ Save ]
```

### Lent & Borrowed
```
You will get   1,500      You owe   800
Ravi      owes you   500    since 12 Dec
Priya     owes you 1,000    since 3 Dec
Arun      you owe    800    since 18 Dec
```

### All screens
| Screen | Purpose |
|---|---|
| Setup | Explains and requests permissions, then imports old SMS |
| Home | Month summary, categories, balances, recent payments |
| Transactions | Search; filter by date, category, merchant, account |
| Transaction detail | Change category, Split, Lent/Borrowed, note, see the original alert |
| Split | Choose people, equal or custom shares |
| Lent & Borrowed | Balance per person |
| Person | Every loan, split and repayment behind the balance |
| Add manually | Cash spending, cash loan, or a bill a friend paid |
| Needs review | Unclear alerts and possible duplicates |
| Trends | Compare months and categories |
| Settings | Accounts, categories, alert sources, backup, app lock |

---

## 4. Money rules

These decide whether the totals can be trusted. Each one needs tests.

| Event | Spending | Income | Person's balance |
|---|---|---|---|
| Normal debit | + amount | | |
| Normal credit | | + amount | |
| Split you paid | + your share only | | they owe + their share |
| Split a friend paid | + your share | | you owe + your share |
| Lent | | | they owe + amount |
| Borrowed | | | you owe + amount |
| Repayment received | | | they owe − amount |
| Repayment made | | | you owe − amount |
| Refund | − amount, in the original category | | |
| Transfer between own accounts | | | |
| Credit card bill payment | | | |
| ATM withdrawal | + amount, as "Cash" | | |

- **Card bills:** each card purchase was already counted, so counting the bill would double it.
- **Cash:** a manual cash expense moves money out of that month's "Cash" amount into its own category.
  Total spending rises only when manual cash entries exceed that month's withdrawals.
- **Uneven splits:** leftover paise go to your share. Shares must always add up to the total.
- **Net balance:** if Ravi owes 400 and you owe Ravi 150, show "Ravi owes 250" with details beneath.
- **Part payments:** 200 returned on 500 leaves 300. Paying too much flips the balance.
- **No assumptions:** a loan, split or repayment is recorded only after a tap.
- **Editing:** changing or deleting a payment updates or removes its splits and balance entries in the
  same database transaction. If a repayment is already recorded against it, warn first.

---

## 5. Data model

Amounts are whole paise in a `Long`, never decimals. Times are stored in UTC and shown in the
phone's time zone.

| Table | Main fields |
|---|---|
| `account` | id, label, bank, last4, type (bank, card, wallet) |
| `alert` | id, source, sender, body, receivedAt, contentHash (unique), status, transactionId? |
| `transaction` | id, amountMinor, direction, kind, occurredAt, accountId?, merchantId?, categoryId?, paidByPersonId?, reference?, origin, note |
| `merchant` | id, displayName, defaultCategoryId? |
| `merchant_alias` | rawText (unique), merchantId |
| `category` | id, name, icon, colour |
| `person` | id, name |
| `person_alias` | rawText (unique), personId |
| `split_share` | id, transactionId, personId? (empty = you), amountMinor |
| `ledger_entry` | id, personId, amountMinor (+ they owe you, − you owe them), type, transactionId?, occurredAt, dueDate?, note |

- `kind`: normal, lent, borrowed, repayment, refund, self-transfer, card-bill, atm.
- `origin`: automatic, import, manual.
- A person's balance is always the **sum of their ledger entries**. It is never stored separately, so
  it can't drift.
- `paidByPersonId` is set when a friend paid the bill. No money left your account in that case.

---

## 6. Technical design

### Stack
| Part | Choice | Reason |
|---|---|---|
| Language | Kotlin | Direct access to SMS, notifications and background work |
| UI | Jetpack Compose, Material 3 | Standard for new Android apps |
| Database | Room (SQLite) | On-device, with tested migrations |
| Background | WorkManager | Import and catch-up scans |
| Settings | DataStore | Small preferences |
| Tests | JUnit, Robolectric, Compose UI tests | Most tests run without a phone |

Minimum Android 8.0 (API 26). Use the latest stable SDK and library versions at M0, and pin them in
`gradle/libs.versions.toml`.

### Structure
```
tracksss/
├── core/          Pure Kotlin, no Android code
│   ├── parse/     Filter, bank patterns, general parser
│   ├── dedupe/    Duplicate rules
│   ├── categorise/
│   └── ledger/    Split, balance and totals maths
├── app/           Android app
│   ├── data/      Room tables, queries, repositories
│   ├── ingest/    SMS receiver, inbox scan, notification listener
│   ├── notify/    Payment notifications and their buttons
│   └── ui/        One package per screen
└── testdata/      Made-up or scrubbed alerts with expected results
```
Everything that can make a total wrong lives in `core`, where it can be tested quickly.

### Permissions
| Permission | Used for | If refused |
|---|---|---|
| `RECEIVE_SMS` | Detect new payments | Catch up by inbox scan |
| `READ_SMS` | Import and catch-up scans | New payments only |
| `POST_NOTIFICATIONS` | Show the Split and Lent buttons | Use the same buttons inside the app |
| Notification access (M6) | Read payment app alerts | SMS only |
| Contacts | **Not requested.** Names are typed once and remembered | |
| `INTERNET` | **Never requested** | |

### Android details to get right
- Join multi-part SMS before parsing.
- Split and Lent must open their screen directly from the notification. Android 12+ blocks opening it
  through a receiver or service.
- Android 13+ may block SMS and notification access for directly installed apps until "Allow restricted
  settings" is turned on. Setup must detect this and show the steps.
- RCS chat messages may not appear in the SMS inbox. Notification access covers some of these.

### Privacy
- No internet permission, analytics, ads or crash reporting service. A test checks the final manifest.
- Android cloud backup is off, so the database isn't copied to a Google account.
- Text from ignored messages, including OTPs, is never stored or logged.
- Notification access reads only the apps chosen in Settings.
- Backup is a file you save yourself. It contains financial data, and the app says so.

---

## 7. Milestones

Each milestone ends with something that can be run and checked. Finish its checks before moving on.

### M0: Setup
- [x] Android SDK (already installed through Homebrew; platform 37.2 added; Android Studio isn't needed)
- [x] Create the `core` and `app` modules, version catalog, lint and formatting
- [x] Add the test that fails if the app requests internet access or allows Android backup
- [ ] Turn on USB debugging on the phone

**Done when:** an empty app opens on the phone, and tests pass with one command.

**Checked so far:** `./gradlew check` passes, and the app opens on an Android 16 emulator. Not yet run on the phone.

### M1: Understanding alerts (`core`)
- [ ] Collect 5 to 10 scrubbed real alerts per bank in `testdata/`
- [ ] Filter, bank patterns and general parser
- [ ] Tests for debit, credit, card, ATM, refund, failed payment, OTP, offer and payment request

**Done when:** every sample gives the expected result, and no OTP, offer or failed payment becomes a transaction.

### M2: Automatic tracking
- [ ] Database tables and migration tests
- [ ] Permission setup, including the restricted settings steps
- [ ] New SMS detection, old SMS import with progress, catch-up scans
- [ ] Duplicate merging
- [ ] Transactions list, detail and Needs review

**Done when:** old payments appear after setup, a new real payment appears without opening the app, and
running the import twice adds nothing.

### M3: Categories and Home
- [ ] Starting categories and a list of common merchants
- [ ] Correcting a category updates that merchant's past and future payments
- [ ] Mark self-transfers, card bill payments and refunds
- [ ] Home summary, search and filters

**Done when:** Home totals match a hand count of one month's bank statement.

### M4: Lent & Borrowed
- [ ] People and remembered names
- [ ] Mark a payment as Lent or Borrowed; add cash loans manually
- [ ] Payment notification with Lent and OK
- [ ] Repayment suggestions, part payments, optional due date with a reminder
- [ ] Balance and Person screens

**Done when:** lend 500, receive 200, and the app shows 300 owed with spending and income unchanged.

### M5: Split
- [ ] Split screen with equal and custom shares
- [ ] Split button on the notification and on every payment
- [ ] Bills a friend paid
- [ ] Edit and undo; frequent people listed first

**Done when:** a 1,200 payment split three ways adds 400 to spending, two people each owe 400, and undo
restores everything.

### M6: Notification detection
- [ ] Notification access setup and a list of allowed apps
- [ ] Patterns for the payment apps actually used
- [ ] Duplicate tests using SMS and notification pairs, in both orders

**Done when:** a payment that triggers both alerts appears once, and one with no SMS still appears.

### M7: Finish
- [ ] Trends screen
- [ ] CSV export; full backup and restore
- [ ] Optional fingerprint or PIN lock
- [ ] Dark mode, large text and screen reader checks
- [ ] Signed release build, with the signing key kept outside the repo and backed up

**Done when:** a backup restores correctly on a fresh install, and the app has run for a week of normal use
with every missed or wrong payment fixed.

### Later ideas
Budgets, subscription detection, bank statement import, encrypted backup, home screen widget.

---

## 8. Testing
- **`core`:** table-driven tests for every parser, duplicate and money rule in sections 2 and 4.
- **Always true:** shares add up to the total, balances equal the sum of entries, and processing an alert
  twice changes nothing. Test these with random inputs.
- **Database:** migrations, plus edit and delete across linked records.
- **On the phone:** real SMS, notification buttons, a restart, and battery saver on.
- **Every wrong or missed alert** becomes a scrubbed sample in `testdata/` before it is fixed.

---

## 9. Risks
| Risk | Response |
|---|---|
| Bank changes its message wording | General parser as fallback; unclear alerts go to Needs review |
| Phone maker stops background apps | Catch-up scans; setup explains the battery setting |
| Wrong duplicate merge hides a payment | Merge only on strict rules; ask when unsure; allow undo |
| Merchant name missing or unreadable | One tap to name it, then remembered |
| Payments that send no alert | Manual entry; compare with a statement in M3 |
| Android tightens direct installation | Check current rules at M0; installing over USB is the fallback |
| Phone lost, data gone | Backup file, with a reminder if none was made recently |

---

## 10. Open questions
1. Which banks and cards are used? Needed for M1.
2. Which payment apps are used? Needed for M6.
3. Do small payments send an SMS too? If many don't, move M6 ahead of M4.
4. Which phone model and Android version? Affects battery and permission steps.
5. Is everything in Indian rupees? This plan assumes so.

---

## 11. Decisions log
| Date | Decision | Status |
|---|---|---|
| 2026-12-22 | Android app | Chosen by the owner |
| 2026-12-22 | Payments are captured automatically, not typed in | Chosen by the owner |
| 2026-12-22 | Track money lent and borrowed | Chosen by the owner |
| 2026-12-22 | Split button when a payment is detected, with people's names | Chosen by the owner |
| 2026-12-22 | SMS first, then notifications | Approved with this plan |
| 2026-12-22 | Kotlin and Compose, on-device only, installed directly | Approved with this plan |
| 2026-12-22 | Money rules for cash, card bills and refunds (section 4) | Approved with this plan |

---

## 12. Status
M0 is built and passes its checks. Remaining: open it on the phone. Next: M1, which needs scrubbed sample alerts.
