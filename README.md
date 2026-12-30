# Pitstop source

The Android code is in app/src/main/java/app/petrollog/MainActivity.java.
The Google Apps Script is in apps-script/Code.gs. It is attached to the Google Sheets copy of the workbook.

## How entries reach the sheet

In Pitstop, the user enters their Google Apps Script web app URL ending in /exec and their access key. When they tap Save fill-up, the app sends the fill-up, access key and a unique entry ID over HTTPS. Google runs doPost in the deployed Apps Script. The script checks the key, appends the entry to Sheet1, adds the litres and kilometre formulas, and returns the row number. A retry uses the same entry ID to avoid a duplicate row.

Google hosts the script and the spreadsheet. The APK runs on the phone. The download page only distributes the files.

## Edit the Android app

Open this folder as a project in Android Studio. This configuration uses JDK 17, Gradle 8.9 and Android SDK 35. Use Gradle 8.9 as the local Gradle distribution or create a wrapper with an installed copy of Gradle 8.9 by running gradle wrapper. Build with Android Studio or run gradle assembleDebug. An APK built with a different signing key cannot update an installed copy in place. Keep your original signing key private when building updates.

## Edit the online script

Open the Google Sheet and choose Extensions → Apps Script. Edit and save Code.gs there. To update the live version and keep the same /exec URL, choose Deploy → Manage deployments, edit the existing web app deployment, select New version, then deploy. The original setup function initializes the private key and the hidden retry-ID column. A normal code update does not require resetting the key.

## Service reminders

ServiceSchedule.java contains the seven service windows from the workbook. The phone stores checkmarks. Enable notifications to receive a reminder on the first day of the next unchecked service window, around 9 am local time. If the first day has already passed, the app issues the reminder when it can. Android can delay delivery. The kilometre ranges are displayed as a reference.

## Recent fill-up

After a successful save, the app shows the latest fill-up and the running predicted-km total returned from column G. It also shows the per-fill-up estimate at 45 km/L. To enable the running total, update the existing web app deployment with this version of Code.gs. The total appears after a fill-up is saved with the updated app and script.

## Quick amounts and odometer

The amount chips fill in common rupee values. Full selects or recalls the amount from your last fill-up marked Full on this phone. If there is no previous amount, enter what you paid.

Update your existing web app deployment with the bundled Code.gs to save odometer readings in column J. For consecutive fill-ups with increasing readings in date order, the app uses the distance between readings for that interval. Otherwise it shows the 45 km/L estimate. Existing sheet rows are preserved.

## Refresh Last log

Starting with Pitstop 2.2, reopening the app or tapping Last log refreshes the summary from Sheet1. If the last fill-up was removed, the summary falls back to the preceding entry, or disappears if there are no fill-ups. While offline, the app retains its cached summary. Deploy the matching Apps Script as a new version of your existing web app to enable refresh.

## App updates

Pitstop checks the public GitHub Releases feed when it opens. Use **Sheet → Check updates** to check manually. When prompted, tap **Update** and confirm installation in Android.

For each future update, increment both Android version fields and publish a normal GitHub release tagged with the matching version, such as `v2.6`. Attach the APK as `Pitstop.apk` or `Pitstop-2.6.apk`. Sign updates with the same release key used for the installed APK. The app checks the downloaded package name, version code, and signing certificate before opening the installer.
