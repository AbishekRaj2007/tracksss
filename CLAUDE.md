# CLAUDE.md

Guidance for Claude Code when working in this repository.

## Project
**Tracksss**: a personal Android app that records debits and credits automatically from bank SMS and
app notifications, categorises spending, and tracks money lent, borrowed and split with friends.

The full design, money rules and milestones are in `PLAN.md`. Read it before starting a milestone, and
update it when a decision changes.

**The point of the app is no manual work.** When a design choice trades user effort against code
effort, spend the code effort.

## Current state
M0 to M7 are built. The app imports old bank SMS, records new ones as they arrive, merges duplicates, and shows
payments, monthly totals by category and a Needs review screen. Eligible debits offer Voice Split, Split and Lent.
Voice Split uses on-device English recognition and requires confirmation before saving.
Lent & Borrowed shows who owes whom, asks before recording a repayment, and reminds on due dates. A payment can be split
equally or by custom amounts, and a bill a friend paid can be added. Payments are also read
from the notifications of apps the user allows. Trends compares months, and Settings has backup, restore, CSV export and
an app lock. Home, Payments, People and Trends are tabs at the bottom. All of it was checked
on an emulator with made-up messages only, and the signed release
build is now on the owner's phone, where the first import looked right. M0 is done; the others stay open until their
"Done when" checks pass there.
Next is a week of real use, fixing each missed or wrong payment.
Update this section at the end of each milestone.

## Stack
- Kotlin, Jetpack Compose, Material 3
- Room, WorkManager, DataStore, coroutines and Flow
- JUnit, Robolectric (pinned to SDK 36 in `robolectric.properties`), Compose UI tests
- minSdk 26. Versions are pinned in `gradle/libs.versions.toml`; don't hard-code them elsewhere.

## Commands
The SDK is at `/opt/homebrew/share/android-commandlinetools`; `local.properties` (not committed) points to it.
`adb` is in its `platform-tools/` folder and isn't on the PATH. The test emulator is named `tracksss`.
```bash
./gradlew check                    # everything: tests, lint, formatting, privacy check
./gradlew spotlessApply            # fix formatting
./gradlew :core:test               # parser, duplicate and money rules; fastest check
./gradlew test                     # all tests that don't need a phone
./gradlew lint                     # Android lint
./gradlew :app:assembleDebug       # build the debug app
./gradlew :app:installDebug        # install on an emulator
./gradlew :app:installRelease      # install on the phone; needs the signing key
./gradlew connectedAndroidTest     # tests on a phone or emulator
```
Send a fake bank SMS to a running **emulator** (doesn't work on a real phone;
`tracksss` is the emulator's name, and a sender such as `VM-TESTBK` works):
```bash
adb emu sms send VM-TESTBK "Rs.320.00 debited from A/c XX1234 to SWIGGY. Ref 000000000001"
```

## Layout
- `core/`: pure Kotlin with no Android imports. Parsing, duplicates, categories, split and balance maths.
- `app/data/`: Room tables, queries and repositories.
- `app/ingest/`: SMS receiver, inbox scan, notification listener. Passes alerts to `core`; no parsing here.
- `app/notify/`: payment notifications, their buttons, and due-date reminders.
- `app/ui/`: one package per screen. No money maths here.
  `Theme.kt` has the colours and shapes, and `Components.kt` the shared pieces (`Panel`, `EntryRow`, `AmountHeader`,
  `FormColumn`, the bottom tabs). Use these instead of styling a screen by itself.
- `app/backup/`, `app/lock/`: backup file, restore, CSV export, and when the app locks.
- `core/categorise`, `core/ledger`: known merchants, monthly totals, loan balances and split shares.
- `app/schemas/`: every version of the database. Commit new files; never edit old ones.
- `testdata/`: made-up or scrubbed alerts with expected results.

## Rules that must not be broken

### Privacy
- Network access is for user-started Mac sync over local Wi-Fi. Keep cleartext disabled and the sync API
  read-only. Never add analytics, ads, crash reporting or a cloud data service.
- Never commit real bank messages, account numbers, names, balances or reference numbers. Replace them
  with made-up values **before** writing them to a file.
- Never log message text, amounts, names or account numbers, including in debug builds.
- Never store or log the text of ignored messages, especially OTPs.
- Keep Android cloud backup off.
- Read notifications only from apps the user has allowed.
- Never commit signing keys, `local.properties`, databases or exported backups.

### Money
- Store amounts as whole paise in a `Long`. Never use `Float` or `Double` for money.
- Follow the table in `PLAN.md` section 4. Change the table before changing the behaviour.
- Loans, repayments, self-transfers and card bill payments are never spending or income.
- Only the user's own share of a split counts as spending.
- A split is ordinary spending with ledger entries for the others. Your share is worked out, never stored.
- Split shares must add up exactly to the total. Leftover paise go to the user's share, or to the first
  people when the user isn't part of it.
- A person's balance is the sum of their ledger entries. Never store it separately.
- Write a payment and its splits and ledger entries in one database transaction.

### Detection
- Never guess an amount or direction. Send unclear alerts to Needs review.
- Never record a loan, split or repayment without a tap from the user.
- Processing the same alert twice must change nothing.
- Never merge payments that have different reference numbers.
- Treat alert text as untrusted input. The parser must not crash on any text.

## Android notes
- Join multi-part SMS before parsing.
- The same SMS reaches the app twice: live and from the inbox. `PaymentRepository.alreadySeen` pairs the two copies
  one to one. Don't replace this with a "same text" check, or a second real payment with equal text is lost.
- `PaymentAppListener` gets every app's notifications. Check the allowed list before looking at the content.
- Apps post the same notification again. `PaymentRepository.isRepost` drops repeats; anything less certain is asked about.
- Keep the SMS receiver short; hand longer work to WorkManager.
- Notification buttons that open a screen must use an activity `PendingIntent` directly. Android 12+ blocks
  opening it through a receiver or service.
- Don't rely on background delivery alone. The catch-up scan must find anything missed.
- In a `LazyColumn`, keep one always-present item at the top. Items that load above the first visible one push it down,
  so the screen opens scrolled.
- `PaymentRepository.process` returns the new payments. Only live alerts and later scans may notify, never the first import.
- A `Category` is a `BuiltInCategory` or an `OwnCategory`. Payments and merchants store the name of an own category
  (`own:Friend`), so rename and delete go through `PaymentRepository`, which changes them all.
- `BackupStore` copies tables by column name, so older files still restore. When adding a table, add it to its list, after
  the tables it refers to. New columns need a default value.
- Restoring clears `smsId` and the last scan time, because another phone numbers its messages differently.
- The signing key is in `~/.tracksss-signing/`. Always install the release build on the phone: Android refuses to update
  between debug and release, and uninstalling to switch deletes the data.
- Every permission can be refused. The app must still work with whatever was granted.

## How to work
- Work on one milestone at a time, in order, and tick its boxes in `PLAN.md` as they are finished.
- In `core`, write the failing test first.
- When an alert is missed or read wrongly, add a scrubbed sample to `testdata/` first, then fix it.
- Every database change needs a Room migration and a test. Never use destructive migration, because the
  data can't be downloaded again.
- Put user-visible text in string resources.
- Ask before adding a dependency, a permission or a feature that isn't in `PLAN.md`.
- Don't call a milestone done until its "Done when" check passes. State which checks ran on a real phone and
  which didn't.

## Adding a bank
1. Add scrubbed samples to a file in `testdata/alerts/`: debit, credit, and at least one message that must be
   ignored. The format is in `testdata/README.md`; every sample there is a test automatically.
2. Run `./gradlew :core:test`. If they all pass, nothing else is needed.
3. Otherwise, improve the general rules in `core/parse/`. Add a bank-specific pattern only when a general rule
   can't work.
4. Run all `core` tests to confirm no other bank broke.

## Git
- Remote: `origin` → https://github.com/AbishekRaj2007/tracksss. The owner works on `main`.
- Commit or push only when asked. Keep commits small, with a message saying what changed and why.
