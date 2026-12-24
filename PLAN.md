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
- Offer **Voice Split**, **Split** and **Lent** on eligible debit notifications.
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
- Financial data reaches a server or an unpaired device.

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
Notifications ──┘     │         │                                               [Voice Split][Split][Lent]
                      │         └─ not understood ─> "Needs review" list
                      └─ OTP, offer, reminder ─> ignored, text not stored
```

### Filter
Keep an alert only if it has an amount **and** a word showing money already moved (debited,
credited, spent, paid, received, withdrawn). Drop OTPs, offers, payment requests, due-date
reminders, failed or declined payments, and balance-only messages.

### Parse
- One general parser reads every bank's wording. Bank-specific patterns are added only if a real message needs one.
- Output: amount, direction, kind, account ending, merchant or person, reference number.
- The payment time is when the alert arrived, because dates inside alerts vary and often have no time.
- If the amount or direction is unclear, the alert goes to **Needs review**. Never guess either one.
- Messages from a full phone number are ignored: they are from a person, or a scam posing as a bank.
- Text shown by a messaging app counts only if it names an account or a long reference number, so what friends write is
  never recorded.

### Merge duplicates
1. Same reference number, amount and direction within 3 days: same payment, merge.
2. No shared reference, but same amount and direction from **different sources** within 10 minutes:
   merge, and keep the better merchant name. All SMS are one source, and each app is its own.
   If the names clearly differ, merge only within 2 minutes, because a shop's legal name and brand can differ.
   Later than that, keep both and ask, so that a second payment of the same amount is never lost.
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
[ Voice Split ]   [ Split ]   [ Lent ]
```
For money received from someone who owes you:
```
Received 400 from Ravi. Is this a repayment?
[ Yes ]   [ No ]
```

### macOS dashboard

The desktop companion reads an exported Android JSON backup on the Mac. It offers a
monthly overview with trends and category drill-down, a filterable transaction table,
and per-friend opening and closing balances with itemised entries. The app sandbox
grants read access to files chosen by the user. Imported records stay in memory and
the interface shows the backup timestamp. It uses the Mac’s time zone for month
boundaries.

An optional read-only sync session listens on the phone’s private Wi-Fi IPv4 address
while Settings → Mac sync stays open. The Mac compares the displayed certificate
fingerprint, then pins the full certificate for a session protected by a fresh code.
It polls the phone directly and only replaces the dashboard after decoding a complete
snapshot. Sync omits raw alerts, bank references and account endings. The phone remains
the editable ledger. See the README for pairing and the native build command.

### Monthly settlements

Open People → Monthly settlements to review the net amount owed in either direction.
The opening balance carries forward earlier entries. The closing balance includes
the selected month’s splits, loans and repayments. Expand a friend’s breakdown to
see their individual entries. Their WhatsApp preview starts with opening and closing
balances and can optionally include the month’s entries. Tracksss calculates offline.

### Voice Split
Use the Home mic, an outgoing payment’s notification or the Voice Split app shortcut.
For Galaxy phones whose side button picker only lists apps, install the optional
`:voice-launcher:assembleRelease` APK alongside Tracksss. Select Voice Split under
Settings → Advanced features → Side button → Double press → Apps. This launcher has no
permissions and opens the same protected screen as the Home mic.
A notification pins one payment. The shortcut looks for unsplit debits from the last 15 minutes,
waits for delayed alerts and asks which payment to use when several match.

Say “Split sixty equally with Mira and Ravi” or “Split 60, Mira 25, Ravi 20, rest mine”.
Interim speech results appear as they arrive. A stated total lets the app preview the shares before
the bank alert arrives. A confirmed split without a payment stays on Home and in local backups.
Only one eligible bank debit for the exact amount within 15 minutes before or after the request can
match automatically. Ambiguous splits stay pending for manual linking or removal. Only the linked
payment changes balances, and an alert imported later can still match by its payment timestamp.
Check the payment and shares, then say “Confirm” or “Cancel”. You can also confirm by tapping.
Voice input requires microphone access and Android 12 or later with on-device English recognition.
Android’s on-device recognizer handles speech and receives saved names as hints when supported.
A local averaged perceptron reads word sequences with names and amounts replaced by placeholders.
It distinguishes equal shares, friends only, custom allocations, per-person amounts and a fixed payer share.
The app binds those roles to the original people and amounts, checks the arithmetic and shows an editable preview.
Confirmation uses a separate strict command. The app never passes it through the intent model.
During review, say “Change Mira to 25” or “Change Mira to 25 and give the rest to Ravi”.
Review the new shares and confirm separately. A corrected name can be linked to an existing
person with “Correct and remember”. Remove voice-only aliases from the person's profile.
Create and edit named groups in People, then say “Split 600 with Office Friends” for an
equal split. Group membership uses person IDs and is included in local backups.
The trained weights are in `core/src/main/resources/split-context.tsv`. Regenerate them with
`python3 scripts/train_split_context.py` using only synthetic phrases.
The Home mic and side-button shortcut also answer balance and spending questions.
Say “Who owes me?” or “How much did I spend on food last month?”.
“Record 150 cash spent on lunch” prepares an expense for confirmation.
Say “Mira returned 500 in cash” to prepare a cash repayment, or choose a matching
bank transaction when the instruction leaves out cash. A preview never writes to the ledger.
Audio and transcripts are never stored by Tracksss. If speech is unavailable, type the same command.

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
| Settings | Payment apps, app lock, backup, restore and CSV export |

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
- **Cash loans:** cash you lend or pay back also comes out of that month's "Cash" amount, because it wasn't spent.
- **Uneven splits:** leftover paise go to your share, or to the first people if you aren't part of the split. Shares
  must always add up to the total.
- **Cash splits:** the whole amount comes out of "Cash", but only your share is spending.
- **Net balance:** if Ravi owes 400 and you owe Ravi 150, show "Ravi owes 250" with details beneath.
- **Part payments:** 200 returned on 500 leaves 300. Paying too much flips the balance.
- Repayment suggestions check existing and new payments after a debt began. The default requires one tap.
  An explicitly trusted alias can settle a new, exact incoming balance. Partial and historical matches still ask.
- People can have short names and several linked bank names or UPI handles. Merges show the combined balance first.
- A repayment selected from a split applies to that share. Other payments offset the oldest open amounts first.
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
| `transaction` | id, amountMinor, direction, kind, occurredAt, accountId?, merchantId?, categoryId?, reference?, origin, note |
| `merchant` | merchantKey (one key for all spellings of a name), name?, category?, ownAccount |
| `own_category` | name (ignoring capitals). Only the categories the user added; the built-in ones are a fixed list in code |
| `person` | id, name |
| `person_alias` | merchantKey (unique), personId, label?, trustedSince? |
| `ledger_entry` | id, personId, paymentId, amountPaise (+ they owe you, − you owe them), occurredAt, dueOn?, settlesPaymentId? (a cash loan is a payment too; its kind says lent, borrowed or repayment) |

- `kind`: normal, lent, borrowed, repayment, refund, self-transfer, card-bill, atm.
- `origin`: automatic, import, manual.
- A person's balance is always the **sum of their ledger entries**. It is never stored separately, so
  it can't drift.
- A split has no table of its own. Each person's share is their ledger entry on the payment, and your share is the rest,
  so the shares always add up to the total.
- When a friend paid the bill, the payment holds only your share and its ledger entry is negative. No money left your
  account in that case.

---

## 6. Technical design

### Stack
| Part | Choice | Reason |
|---|---|---|
| Language | Kotlin | Direct access to SMS, notifications and background work |
| UI | Jetpack Compose, Material 3 | Standard for new Android apps |
| Look | Near black, muted violet gradient and lavender controls, four bottom tabs | Home shows a time range and signed payments. Payment details use sage for incoming, clay for outgoing and steel blue for transfers. |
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
- No analytics, ads or crash reporting. The merged manifest check requires cleartext traffic and cloud backup to stay off.
- Android cloud backup is off, so the database isn't copied to a Google account.
- Text from ignored messages, including OTPs, is never stored or logged.
- Notification access reads only the apps chosen in Settings.
- Backup is a file you save yourself. It isn't encrypted and contains bank messages, and the app says so.
- The app lock uses Android's own fingerprint and PIN screen. It asks at every start and after more than a minute
  away, and hides the app's contents in the list of recent apps.

---

## 7. Milestones

Each milestone ends with something that can be run and checked. Finish its checks before moving on.

### M0: Setup
- [x] Android SDK (already installed through Homebrew; platform 37.2 added; Android Studio isn't needed)
- [x] Create the `core` and `app` modules, version catalog, lint and formatting
- [x] Check that the app disables cleartext traffic and Android cloud backup
- [x] Turn on USB debugging on the phone

**Done when:** an empty app opens on the phone, and tests pass with one command.

**Checked so far:** `./gradlew check` passes, and the app opens on an Android 16 emulator and on the owner's phone
(Android 16, signed release build, 2026-12-22). M0 is done.

### M1: Understanding alerts (`core`)
- [ ] Collect 5 to 10 scrubbed real alerts per bank in `testdata/`
- [x] Filter and general parser
- [x] Made-up samples and tests for debit, credit, card, ATM, refund, failed payment, OTP, offer and payment request

**Done when:** every sample gives the expected result, and no OTP, offer or failed payment becomes a transaction.

**Checked so far:** every made-up sample passes, and damaged or very long text doesn't crash or stall the parser.
Not yet tried on real bank messages, so M1 stays open.

### M2: Automatic tracking
- [x] Database tables for payments and alerts. Version 1 of the schema is saved in `app/schemas`; migration tests
      start with the first change to it, in M3
- [x] Permission setup, including the restricted settings steps
- [x] New SMS detection, old SMS import with progress, catch-up scans
- [x] Duplicate merging, which can be undone
- [x] Payments list, detail and Needs review

**Done when:** old payments appear after setup, a new real payment appears without opening the app, and
running the import twice adds nothing.

**Checked so far:** all of this works on an Android 16 emulator with made-up messages, including a new SMS while
the app is closed. On the phone, the owner says the import of real messages looks right. Still to see there: a new real
payment appearing with the app closed. M2 stays open until then.

### M3: Categories and Home
- [x] Starting categories and a list of common merchants
- [x] Correcting a category updates that merchant's past and future payments
- [x] Add, rename and delete your own categories (added after M7)
- [x] Rename a merchant once, for all of its payments
- [x] Mark self-transfers, card bill payments and refunds
- [x] Home summary, search and filters
- [x] Add cash spending by hand (the cash rule in section 4 needs it)

**Done when:** Home totals match a hand count of one month's bank statement.

**Checked so far:** totals match a hand count of made-up messages on an emulator, and updating from the M2 version
kept its data. Not yet compared with a real statement, so M3 stays open.

### M4: Lent & Borrowed
- [x] People and remembered names
- [x] Mark a payment as Lent or Borrowed; add cash loans manually
- [x] Payment notification with Lent and OK
- [x] Repayment suggestions, part payments, optional due date with a reminder
- [x] Balance and Person screens

**Done when:** lend 500, receive 200, and the app shows 300 owed with spending and income unchanged.

### M5: Split
- [x] Split screen with equal and custom shares
- [x] Split button on the notification and on every payment
- [x] Bills a friend paid
- [x] Edit and undo; frequent people listed first

**Done when:** a 1,200 payment split three ways adds 400 to spending, two people each owe 400, and undo
restores everything.

### M6: Notification detection
- [x] Notification access setup and a list of allowed apps
- [ ] Patterns for the payment apps actually used (general patterns are built and tested on made-up text; each
      app the owner uses still needs a real, scrubbed sample)
- [x] Duplicate tests using SMS and notification pairs, in both orders

**Done when:** a payment that triggers both alerts appears once, and one with no SMS still appears.

### M7: Finish
- [x] Trends screen
- [x] CSV export; full backup and restore; a reminder after 30 days without a backup
- [x] Optional fingerprint or PIN lock
- [x] Dark mode, large text and screen reader checks (labels were checked; listening with TalkBack on the phone is left)
- [x] Signed release build, with the signing key kept outside the repo
- [ ] Copy the signing key somewhere safe besides this computer (only the owner can do this)

**Done when:** a backup restores correctly on a fresh install, and the app has run for a week of normal use
with every missed or wrong payment fixed.

**Checked so far:** on an emulator, a backup restored on a fresh install gave back every row unchanged, also in the
signed release build, and reading the inbox again added only messages newer than the backup. The week of normal use
hasn't started, so M7 stays open.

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
| 2026-12-22 | Categories are a fixed list; a merchant's category and name are applied when reading, not copied to each payment | Chosen by Claude during M3 |
| 2026-12-22 | The user can add their own categories, such as Friend or Merchant | Chosen by the owner |
| 2026-12-22 | Deleting a category keeps its payments, which go back to the automatic category or none | Chosen by Claude |
| 2026-12-22 | Marking a name as "my own account" covers every payment with that name | Chosen by Claude during M3 |
| 2026-12-22 | Tables are created in the milestone that first uses them; `transaction` is named `payment` in code | Chosen by Claude during M2 |
| 2026-12-22 | One general parser instead of one per bank; alert arrival time is the payment time | Chosen by Claude during M1 |
| 2026-12-22 | A backup is one JSON file with every table; restoring replaces everything, then reads the inbox again | Chosen by Claude during M7 |
| 2026-12-22 | The lock uses Android's own confirmation screen, which needs no new library or permission | Chosen by Claude during M7 |
| 2026-12-22 | The current month is compared with the same days of the month before | Chosen by Claude during M7 |
| 2026-12-22 | Money rules for cash, card bills and refunds (section 4) | Approved with this plan |

---

## 12. Status
M0 is done.
M1's parser is built and passes on made-up alerts. Remaining: check it against scrubbed real ones.
M2 is built and works on an emulator. The first import on the phone looks right to the owner. Remaining: a new real
payment detected on the phone.
M3 is built and works on an emulator. Remaining: compare a month with a real statement.
M4 is built and its "Done when" check passes on an emulator. Remaining: try it on the phone.
M5 is built and its "Done when" check passes on an emulator. Remaining: try it on the phone.
M6 is built and its "Done when" check passes on an emulator with a stand-in app. Remaining: real notifications from the
payment apps the owner uses.
M7 is built and restoring a backup works on an emulator. Remaining: copy the signing key somewhere safe, then use the app
for a week on the phone.
