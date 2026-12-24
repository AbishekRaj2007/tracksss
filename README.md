<div align="center">

# Tracksss

**Know where your money went and who owes what.**

An offline Android expense tracker for bank alerts, voice splits, and monthly settlements.

**Android** · **Kotlin + Compose** · **On-device voice**

[Features](#features) · [Try the voice assistant](#try-the-voice-assistant) · [Build locally](#build-locally)

</div>

<br>

<div align="center">
  <img src="docs/screenshots/home.png" width="290" alt="Tracksss Home screen showing a violet spending chart and category totals" />
  &nbsp;
  <img src="docs/screenshots/monthly-settlements.png" width="290" alt="Tracksss Monthly settlements screen showing balances for two friends" />
  <p><em>Spending overview and monthly settlements with sample data.</em></p>
</div>

## Features

| | |
| --- | --- |
| **Automatic expense tracking** | Import supported bank SMS and capture alerts from payment apps you allow. Tracksss deduplicates overlapping alerts and remembers category corrections. |
| **Spending and trends** | Review debits, credits, and monthly category totals. For a split bill, only your share counts as your spending. |
| **Voice Split** | Say who was involved and how much each person owes. Review equal or custom splits, correct shares by voice, and remember approved name aliases. Confirmed drafts can wait for a matching debit. |
| **Friends and groups** | Track lending, borrowing, and repayments. Create reusable groups for people you often split with. |
| **Monthly settlements** | Review each friend's net balance for a selected month, including amounts carried forward. Preview a per-person statement before opening WhatsApp. |
| **Your data, on your device** | Use app lock, local backup and restore, and CSV export. |

## Try the voice assistant

Open the **Home mic** for general commands, or use the mic on an eligible payment notification to split that payment.

| Say | Tracksss shows |
| --- | --- |
| “Split sixty equally between me, Mira and Ravi.” | A preview with ₹20 per person. |
| “Change Ravi to twenty-five.” | Updated shares while reviewing a split. |
| “Who owes me?” | Outstanding balances owed to you. |
| “How much did I spend on food last month?” | Your spending for that category and month. |
| “Record 150 cash spent on lunch.” | A cash expense ready for confirmation. |
| “Mira returned five hundred in cash.” | A repayment preview if the amount fits the current balance. |

Voice uses Android’s on-device English recognizer and a small local model for interpreting split instructions. It requires Android 12 or later with on-device English speech recognition available. The same screen accepts typed instructions. On compatible Galaxy phones, the optional Voice Split launcher can be assigned to **Settings → Advanced features → Side button → Double press**.

## Privacy

Tracksss calculates ledger balances, interprets voice commands, and prepares statements locally.
The optional Mac sync uses Android’s network permission to connect over Wi-Fi. There is no cloud service. SMS and notification access are optional, and Tracksss only processes app notifications from sources you allow. The app does not store voice recordings or transcripts.

Sharing is explicit. A WhatsApp preview contains the selected friend’s opening and closing balances for that month. You can opt in to include their itemised activity. You choose the recipient and send the message in WhatsApp.

## macOS dashboard

The native desktop app opens a Tracksss JSON backup and shows monthly spending, a
searchable transaction table, and itemised friend statements. It starts with sample data.
Choose **Open backup** to view a file exported from the Android app. Imported records
stay in memory until you clear them or quit. The dashboard uses your Mac’s current
time zone to group transactions into months.

For live updates, open **Settings → Mac sync → Start Mac sync** on your phone and
leave that screen open. On the Mac, choose **Connect phone**, enter the Wi-Fi address
shown on the phone, and check that both fingerprints match before entering the pairing
code. The Mac refreshes about every eight seconds and offers **Sync now**. The code
expires when you stop the phone session or leave its screen. The dashboard keeps the
last received copy in memory until cleared or closed.

Build with macOS Command Line Tools and a compatible macOS SDK. The build runs ledger
checks and creates an ad hoc signed bundle for the current Mac architecture.

```bash
./desktop/build.sh
open build/desktop/Tracksss.app
```

On systems with several installed SDKs, set `TRACKSSS_SDK` to a compatible SDK path
when the default SDK and compiler disagree. The bundle requires macOS 14 or later.

## Build locally

Use **JDK 21** and the **Android SDK Platform 37.2**. The Gradle wrapper manages Gradle. The app supports Android 8.0 and later.

```bash
./gradlew check :app:assembleDebug
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`. Install it on an authorized test device from Android Studio or with `adb install app/build/outputs/apk/debug/app-debug.apk`. Android requires matching signatures when updating an existing install.

Build the optional Galaxy shortcut with `./gradlew :voice-launcher:assembleDebug`. Release signing is configured locally and signing keys stay outside Git.

| Directory | Contents |
| --- | --- |
| [`app/`](app/) | Android UI, permissions, local storage, and alert ingestion |
| [`core/`](core/) | Alert parsing, ledger calculations, and offline split interpretation |
| [`voice-launcher/`](voice-launcher/) | Optional Voice Split entry for Galaxy side buttons |
| [`testdata/`](testdata/) | Sample alerts used to verify the parser |

See the [project plan](PLAN.md) for the ledger rules and implementation details.
