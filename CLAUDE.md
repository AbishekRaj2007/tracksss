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
The plan is approved. M0 is built: an empty app that passes all checks and opens on an emulator, but hasn't
been run on the phone yet. `core` contains only `Money`. Next is M1, which needs scrubbed sample alerts.
Update this section at the end of each milestone.

## Stack
- Kotlin, Jetpack Compose, Material 3
- Room, WorkManager, DataStore, coroutines and Flow
- JUnit, Robolectric, Compose UI tests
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
./gradlew :app:installDebug        # install on the connected phone
./gradlew connectedAndroidTest     # tests on a phone or emulator
```
Send a fake bank SMS to a running **emulator** (doesn't work on a real phone):
```bash
adb emu sms send VM-TESTBK "Rs.320.00 debited from A/c XX1234 to SWIGGY. Ref 000000000001"
```

## Layout
- `core/`: pure Kotlin with no Android imports. Parsing, duplicates, categories, split and balance maths.
- `app/data/`: Room tables, queries and repositories.
- `app/ingest/`: SMS receiver, inbox scan, notification listener. Passes alerts to `core`; no parsing here.
- `app/notify/`: payment notifications and their buttons.
- `app/ui/`: one package per screen. No money maths here.
- `testdata/`: made-up or scrubbed alerts with expected results.

## Rules that must not be broken

### Privacy
- Never add the `INTERNET` permission, or any analytics, ads or crash reporting library. Check the merged
  manifest after adding a dependency.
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
- Split shares must add up exactly to the total. Leftover paise go to the user's share.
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
- Keep the SMS receiver short; hand longer work to WorkManager.
- Notification buttons that open a screen must use an activity `PendingIntent` directly. Android 12+ blocks
  opening it through a receiver or service.
- Don't rely on background delivery alone. The catch-up scan must find anything missed.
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
1. Add scrubbed samples to `testdata/`: debit, credit, and at least one message that must be ignored.
2. Add tests with the expected results and confirm they fail.
3. Add the bank's pattern in `core/parse/`.
4. Run all `core` tests to confirm no other bank broke.

## Git
- Remote: `origin` → https://github.com/AbishekRaj2007/tracksss
- Commit or push only when asked. Keep commits small, with a message saying what changed and why.
