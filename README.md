# Pitstop

![Pitstop preview showing a ₹250 fill-up saved from Android to the 2026 fuel log](docs/pitstop.png)

Record fuel purchases and service bills on Android. Pitstop sends them to a Google Sheet in your own Drive, where you can see monthly spending, litres and distance.

## Downloads

| File | What to do with it |
| --- | --- |
| **[Pitstop 2.7 APK](https://github.com/Naeem-Feb17/PitStop/releases/download/v2.7/Pitstop-2.7.apk)** | Install on Android 6.0 or later. [Release notes](https://github.com/Naeem-Feb17/PitStop/releases/tag/v2.7) · [Mirror](https://raw.githubusercontent.com/Naeem-Feb17/PitStop/apk-downloads/Pitstop-2.7.apk) |
| **[Excel template](https://raw.githubusercontent.com/Naeem-Feb17/PitStop/main/templates/Pitstop.xlsx)** | Use this blank workbook to create your own Google Sheet. |
| **[Apps Script](https://raw.githubusercontent.com/Naeem-Feb17/PitStop/main/apps-script/Code.gs)** | Copy the entire file into the Apps Script editor in your Sheet. |

**Already using Pitstop 2.5 or 2.6 from this repository?** Tap **Sheet → Check updates → Update** or install the new APK over your current app. Keep your existing Sheet, URL and key. If saving already works, you can leave your script alone. Version 2.7 adds **Setup guide** and **Excel template** under **Sheet** and checks the APK download branch when GitHub Releases has no usable update.

<details>
<summary>Preview the workbook and its setup page</summary>

![Start here tab with instructions, blank annual totals and a separate example fill-up](docs/workbook.png)

</details>

## Setup

Use a computer for steps 1–4. You need a Google account that can deploy an Apps Script web app with **Anyone** access.

1. **Create your own Sheet.** Upload [Pitstop.xlsx](https://raw.githubusercontent.com/Naeem-Feb17/PitStop/main/templates/Pitstop.xlsx) to [Google Drive](https://drive.google.com/). Open it with Google Sheets and choose **File → Save as Google Sheets**. Continue in the new Google Sheets copy. Keep its sharing set to **Restricted**.
2. **Add the script.** Choose **Extensions → Apps Script**. Open [Code.gs](https://raw.githubusercontent.com/Naeem-Feb17/PitStop/main/apps-script/Code.gs), copy everything, replace the sample code in the editor and click **Save**.
3. **Get your private key.** Select **setup** in the function menu next to **Run**. Run it once, review the permissions and authorize it. Copy the 64 characters after **Android access key** in the execution log. Keep the key private, including in screenshots.
4. **Get the web app URL.** Choose **Deploy → New deployment → Select type → Web app**. Set **Execute as** to **Me** and **Who has access** to **Anyone**. Click **Deploy**. Copy the **Web app URL** ending in `/exec`. Only the web app needs this access. The spreadsheet can stay private.
5. **Connect your phone.** Install the [APK](https://github.com/Naeem-Feb17/PitStop/releases/download/v2.7/Pitstop-2.7.apk). In Pitstop, tap **Sheet**, paste the `/exec` URL and access key, then tap **Connect**. A green dot appears beside **Sheet**.
6. **Save your first fill-up.** Enter the amount, price per litre and station, then tap **Save fill-up**. Check the row number shown on the button against the tab for your fill-up date.

For example, ₹250 at ₹125/L adds **2.00 L** and **90 km** at the default 45 km/L. The example on **Start here** stays outside your totals.

## Find your records

| Tab | What it contains |
| --- | --- |
| **Start here** | Setup links and annual totals for fuel, service costs and distance. |
| **2026** | Fuel entries from row 2, with monthly totals in columns L–Q. |
| **2027** | Fuel entries from row 3. Leave G2 in place so the running total carries over from 2026. |
| **Services** | Seven service windows, completion dates, odometer readings, amounts and status. |

The template covers **2026 and 2027**. The script selects the 2027 tab for 2027 dates and uses the base tab for other dates. The template includes formulas and monthly summaries through row 1001. Blue cells accept manual entries, and green columns calculate litres, distance and the running total.

- **Fuel and mileage.** Use a quick amount or type your own. **Full** recalls the last amount marked Full on this phone. Expand **Fuel type or odometer** to enter a reading. Consecutive increasing readings on the same tab in date order give the interval distance. Otherwise the estimate uses 45 km/L. **Predicted km** is the running total of logged distances.
- **Last log.** Tap the summary or reopen the app to refresh it. To remove a fuel entry without disturbing the monthly table, clear only that entry’s cells in A–J. Pitstop looks for the last valid row in 2027, then 2026. While offline, it shows the cached summary.
- **Service records.** Tap the next service → **Record service** → select the visit. Enter the date, odometer and bill, including ₹0 for a free visit. Tap **Save service**. Saving again updates that visit. A checklist tick alone stays on the phone. Pending service details retry when Pitstop reopens.
- **Reminders.** Enable notifications for the next unchecked service window. The seven dates and km ranges are built into [ServiceSchedule.java](app/src/main/java/app/petrollog/ServiceSchedule.java). Check your vehicle manual before relying on them. Editing dates in the workbook leaves the phone reminders unchanged.
- **1 L reserve.** Tap the reserve line and enter starting litres, starting km and current km. Update the readings yourself after driving or refuelling. The warning appears at an estimated 1 L or less. Always check the vehicle’s fuel gauge.

## Troubleshooting

| If you see | What to check |
| --- | --- |
| **Extensions** is missing | Convert the Excel upload with **File → Save as Google Sheets** first. |
| Connection or key error | Use the web app’s `/exec` URL and the **setup** key from the same script project. Review deployment access. |
| **Retry save** | Check your connection and the on-screen error, then retry the pending entry. The script stores its retry ID in Google Sheets row metadata. No visible ID column is needed. |
| Header error or missing odometer | Compare A–H with the template. Use **Actual Odometer** in J. The current script also accepts the original spelling `pridicuted km` and recognizes older odometer columns in I–K. |
| Services or refresh fail | Update the existing web app deployment using the steps below. Keep one row per service on **Services**. |

Anyone with the web app URL and key can submit records and retrieve your latest fill-up. Do not publish the key or a populated workbook. If the key leaks, delete only `WRITE_KEY` in **Apps Script → Project Settings → Script Properties**, run **setup** again and reconnect each phone with the new key.

## Updates and development

**Update the script.** Replace the code in your existing Apps Script project with [Code.gs](apps-script/Code.gs) and save. Choose **Deploy → Manage deployments → Edit → Version → New version → Deploy**. This keeps your URL and key. Use this script for the new template’s **Predicted km** header. A GitHub change alone does not deploy to Google.

**Update Android.** Tap **Sheet → Check updates** or use the direct APK link above. Pitstop checks GitHub Releases, then the [download branch](https://github.com/Naeem-Feb17/PitStop/tree/apk-downloads) when needed. Android asks before installing. An in-place update needs the same package and signing key.

**Build locally.** Open the repository in Android Studio with JDK 17, Android SDK 35 and Gradle 8.9. With Gradle installed, run `gradle assembleDebug`. The debug APK is at `app/build/outputs/apk/debug/app-debug.apk`. A debug build uses a different signing key.

### Publish a signed update

1. Increment both version fields in [app/build.gradle](app/build.gradle). Sign the APK with the same private release key as the installed app. Keep the key outside Git.
2. On the [apk-downloads branch](https://github.com/Naeem-Feb17/PitStop/tree/apk-downloads), commit the versioned APK and `version.txt` together. For example, `Pitstop-2.7.apk` goes with `2.7`. This makes the build available to the 2.7+ fallback updater.
3. Create a GitHub **draft release** for the source commit using the matching tag, such as `v2.7`. Attach the APK manually or run [Attach signed Pitstop APK](https://github.com/Naeem-Feb17/PitStop/actions/workflows/attach-apk.yml) on `main` with the numeric version and the APK’s SHA-256. The workflow verifies the file, package, version and Pitstop certificate before attaching it to the draft.
4. Review the file and publish a **stable release**. This also makes the update visible to versions 2.5 and 2.6. The in-app installer checks the package name, higher version code and signing certificate.
