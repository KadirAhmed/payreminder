# PayRemind: payment reminders for Android

PayRemind keeps track of your recurring payments (loan repayments, insurance, bills, rent, subscriptions) and sends you a notification before each one is due.

## Features
- Add payments with a name, amount, type, how often it repeats (weekly, fortnightly, monthly, quarterly, yearly or one-off), the next due date and notes.
- Choose when to be reminded for each payment: on the due date or 1, 2, 3, 5, 7, 10 or 14 days before.
- A daily check runs at a time you choose (9:00 AM by default). It notifies you about payments that are coming up and keeps reminding you each day about anything overdue.
- Each notification has a **Mark as paid** button, so you don't need to open the app.
- When you tap **Paid**, the payment moves to its next due date. Monthly payments keep their day of the month: a payment due on the 31st falls on the 28th/29th in February and goes back to the 31st in March. You can undo the change.
- A summary at the top shows what's overdue and your totals for the next 7 and 30 days.
- A payment history is kept for each payment.
- **Import from Excel**: load all your payments from an .xlsx or .csv file, and reminders are set up for each one automatically (see below).
- All data stays on your phone. The app has no account, no internet access and no ads.

## Getting the app onto your phone

### Option A: build with GitHub (no software to install)
1. Create a free account at github.com and make a new **private** repository.
2. Upload every file in this folder to the repository, including the hidden `.github` folder. Use "Add file → Upload files" and drag the folder contents in.
3. Open the **Actions** tab. The "Build APK" job starts on its own and takes about 3–5 minutes.
4. When it shows a green tick, open the run and download **PayRemind-apk** under *Artifacts*. Unzip it to get `app-debug.apk`.
5. Copy the APK to your phone (for example, through Google Drive or email) and open it. Android will ask you to allow installing from that app; allow it.

### Option B: Android Studio
1. Install Android Studio (free) and choose **File → Open** to open this folder.
2. Let it sync. Then plug in your phone with USB debugging on and press **Run ▶**. You can also use **Build → Build APK(s)**.

## Importing from Excel
1. Fill in `PayRemind-template.xlsx` (it comes with the app files), or use your own spreadsheet. Your columns can be in any order, as long as row 1 (or a row near the top) has headers such as **Name**, **Amount**, **Due date** and, optionally, **Frequency**, **Type**, **Remind days before** and **Notes**.
2. Get the file onto your phone (Google Drive, OneDrive or email all work).
3. In PayRemind tap ⋮ → **Import from Excel** and pick the file. You can also open the file from Drive or email and choose **PayRemind**.
4. Check the preview and tap **Import**. Reminders are set straight away, and anything already due soon notifies you immediately.

How the import reads your file:
- Dates can be real Excel dates or text such as `15/12/2026`, `2026-12-15` or `15 Dec 2026`. Text dates are read day first.
- If Frequency is left blank, the payment is treated as Monthly. If Remind is blank, you're reminded 2 days before.
- A repeating payment with a date in the past is moved forward to its next upcoming date.
- Importing again updates payments with the same name instead of creating duplicates, and their payment history is kept.
- Old `.xls` files need to be re-saved as `.xlsx` first. Only the first sheet is read.

## First-run checklist
- Allow notifications when the app asks.
- Tap ⋮ → **Test notification** to confirm reminders reach you.
- Some phones (Samsung, Xiaomi, Oppo, Huawei and others) delay or stop background alarms to save battery. In Settings → Apps → PayRemind → Battery, set the app to **Unrestricted** or **Don't optimise**.
- Reminders are rescheduled automatically when the phone restarts.

## Project layout
```
app/src/main/java/com/payremind/app/
  Payment.kt              data model and repeat-date logic
  PaymentStore.kt         on-device storage
  Reminders.kt            daily alarm and notifications
  Receivers.kt            alarm, "Mark as paid" and reboot handlers
  MainActivity.kt         list screen with summary
  EditPaymentActivity.kt  add/edit screen
  PaymentAdapter.kt       list rows
```
Requires Android 8.0 or newer.
