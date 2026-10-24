# Spending Tracker

Simple dark-themed expense tracker (Kotlin + Jetpack Compose + Room) that records MTN M-Money payments and transfers from SMS automatically.

## Build
1. Open this folder in Android Studio and let Gradle sync (JDK 17+; Android Studio's bundled JDK works).
2. Plug in your phone (USB debugging on) and press Run.
3. On first launch, allow SMS and notification access.

## How capture works
- New SMS: a background receiver records `... RWF transferred to NAME (...)` (category **Transfers**) and `Your payment of ... RWF to NAME ... completed` (category **Payments**) into the **MoMo** account, fee included.
- On every app open it also re-scans recent inbox messages in case one was missed. Settings → "Scan inbox" imports older ones. Duplicates are skipped.
- "Received" messages are ignored — add income manually with the + button.
- Tap any record to change its category, name, amount, date or note. Deleted SMS records don't come back on re-scan.
- Settings → "Test a message" shows how a pasted SMS would be read.
