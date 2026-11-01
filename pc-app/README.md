# Spending Tracker PC

Windows companion for the Android app. Shows the phone's M-Money records one account (SIM) at a time,
so names can be copied into a Google Sheet.

- **Run:** `dist\SpendingTrackerPC.exe` (build it with `build.bat`), or `python spending_tracker_pc.py`.
- **Phone:** Settings → Share with PC → turn on. The PC finds the phone on the Wi-Fi (UDP 8766) and connects
  to it on port 8765 with the PIN shown on the phone. Settings are kept in `%APPDATA%\SpendingTrackerPC`.
- **Google Sheet:** Google Sheet → Automatic sync. While open, this app- **Google Sheet:** the phone sends each received payment to the sheet's `MomoSync.gs` web app by itself;
  this app only shows whether the phone is up to date ("Sheet: up to date" at the top). Payments become new rows
  in the Contributions table, split into 5,000 months, and get receipts emailed (see the top of MomoSync.gs).
