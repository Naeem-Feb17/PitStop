package app.petrollog;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Calendar;
import java.util.Date;
import java.text.SimpleDateFormat;
import java.util.Locale;
import java.util.UUID;
import org.json.JSONObject;

public final class MainActivity extends Activity {
    private static final int INK = 0xff141d18;
    private static final int GREEN = 0xff1b5e3a;
    private static final int MUTED = 0xff5a6960;
    private static final int BACKGROUND = 0xfff3f6f2;
    private static final int FILL = 0xffe6ece5;
    private static final int DIVIDER = 0xffdce3db;
    private SharedPreferences prefs;
    private final Calendar selected = Calendar.getInstance();
    private TextView status, recentHeading, recentDistance, recentDetails;
    private LinearLayout page, recentCard, options;
    private AutoCompleteTextView bunk;
    private EditText amount, price, type, odometer;
    private Button date, save, connection, serviceLine, optionalToggle, fullChip, stationsMenu;
    private Button reserveLine;
    private AppUpdates updates;
    private boolean syncingService;
    private ProgressBar spinner;
    private JSONObject pending;
    private boolean sending, savingEntry, full;
    private String savedLabel;
    private int latestRequest;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        updates = new AppUpdates(this);
        prefs = getSharedPreferences("petrol", MODE_PRIVATE);
        getWindow().setStatusBarColor(BACKGROUND);
        getWindow().setNavigationBarColor(BACKGROUND);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BACKGROUND);
        page = column();
        page.setPadding(dp(18), dp(6), dp(18), dp(10));
        page.setFocusableInTouchMode(true);
        scroll.addView(page);
        if (android.os.Build.VERSION.SDK_INT >= 35) {
            scroll.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets bars = insets.getInsets(
                    android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout());
                int keyboard = insets.getInsets(android.view.WindowInsets.Type.ime()).bottom;
                view.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, keyboard));
                return insets;
            });
        }
        setContentView(scroll);

        buildScreen(page);
        price.setText(prefs.getString("lastPrice", ""));
        try {
            String saved = prefs.getString("pending", "");
            if (!saved.isEmpty()) {
                pending = new JSONObject(saved);
                String[] parts = pending.getString("date").split("-");
                selected.set(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]) - 1, Integer.parseInt(parts[2]));
                date.setText(displayDate(selected.getTime()));
                amount.setText(pending.getString("amount"));
                price.setText(pending.getString("price"));
                bunk.setText(pending.getString("bunk"));
                type.setText(pending.getString("type"));
                odometer.setText(pending.optString("odometer", ""));
                full = pending.optBoolean("full");
                fullChip.setSelected(full);
                if (type.length() > 0 || odometer.length() > 0) setOptionsVisible(true, false);
                status.setText("A save is pending. Tap Retry save to finish it.");
            }
        } catch (Exception ignored) {
            pending = null;
        }
        showStatus(pending == null && !connected() ? "Tap Sheet to connect Google Sheets." : status.getText().toString());
        updateControls();
        if (pending == null && state == null) {
            amount.requestFocus();
            getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE |
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        }
    }

    private void buildScreen(LinearLayout page) {
        LinearLayout header = row();
        TextView title = label("Petrol log", 24, INK);
        title.setTypeface(null, Typeface.BOLD);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        connection = action("Sheet", 13, GREEN, FILL, 20, 42);
        header.addView(connection);
        connection.setOnClickListener(view -> settings());
        add(page, header, 0);

        serviceLine = action("", 13, MUTED, Color.TRANSPARENT, 8, 42);
        serviceLine.setPadding(0, 0, 0, 0);
        serviceLine.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        serviceLine.setSingleLine();
        serviceLine.setEllipsize(android.text.TextUtils.TruncateAt.END);
        serviceLine.setOnClickListener(view -> openChecklist());
        add(page, serviceLine, 0);
        reserveLine = action("", 13, MUTED, Color.TRANSPARENT, 8, 42);
        reserveLine.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        reserveLine.setPadding(0, 0, 0, 0);
        reserveLine.setOnClickListener(view -> openFuelReserve());
        add(page, reserveLine, 0);
        refreshFuelReserve();
        divider(page, 0);

        LinearLayout dates = row();
        dates.addView(fieldLabel("DATE"), new LinearLayout.LayoutParams(0, -2, 1));
        date = action(displayDate(selected.getTime()), 15, INK, Color.TRANSPARENT, 8, 42);
        dates.addView(date);
        date.setOnClickListener(view -> {
            DatePickerDialog picker = new DatePickerDialog(this, (widget, y, m, d) -> {
                selected.set(y, m, d);
                date.setText(displayDate(selected.getTime()));
            }, selected.get(Calendar.YEAR), selected.get(Calendar.MONTH), selected.get(Calendar.DAY_OF_MONTH));
            picker.show();
        });
        add(page, dates, 1);

        int decimal = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL;
        amount = field(page, "AMOUNT PAID (₹)", "250.00", decimal, 16);
        amount.setMinHeight(dp(52));
        amount.setTextSize(20);
        amount.setTypeface(null, Typeface.BOLD);
        LinearLayout chips = row();
        int[] values = {100, 200, 500};
        for (int index = 0; index < values.length; index++) {
            int value = values[index];
            Button chip = action("₹" + value, 13, INK, FILL, 20, 38);
            addChip(chips, chip, index);
            chip.setOnClickListener(view -> {
                full = false;
                fullChip.setSelected(false);
                amount.setText(Integer.toString(value));
                amount.setSelection(amount.length());
            });
        }
        fullChip = action("Full", 13, INK, FILL, 20, 38);
        addChip(chips, fullChip, 3);
        fullChip.setOnClickListener(view -> {
            full = !full;
            fullChip.setSelected(full);
            if (full) {
                if (amount.length() == 0) amount.setText(prefs.getString("lastFullAmount", ""));
                amount.requestFocus();
                amount.selectAll();
                keyboard().showSoftInput(amount, InputMethodManager.SHOW_IMPLICIT);
            }
        });
        add(page, chips, 5);

        LinearLayout required = row();
        price = field(pairColumn(required, false), "PRICE / L", "126.39", decimal, 16);
        LinearLayout stationColumn = pairColumn(required, true);
        TextView stationLabel = fieldLabel("STATION");
        add(stationColumn, stationLabel, 0);
        LinearLayout stationBox = row();
        stationBox.setBackground(shape(FILL, 12));
        bunk = new AutoCompleteTextView(this);
        configureInput(bunk, "HP Siripuram", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS, 120);
        bunk.setBackgroundColor(Color.TRANSPARENT);
        bunk.setThreshold(1);
        stationLabel.setLabelFor(bunk.getId());
        stationBox.addView(bunk, new LinearLayout.LayoutParams(0, -2, 1));
        stationsMenu = action("⌄", 18, MUTED, Color.TRANSPARENT, 12, 44);
        stationsMenu.setContentDescription("Show recent petrol stations");
        stationsMenu.setPadding(0, 0, 0, 0);
        stationBox.addView(stationsMenu, new LinearLayout.LayoutParams(dp(36), -2));
        stationsMenu.setOnClickListener(view -> {
            bunk.requestFocus();
            refreshStations();
            if (bunk.getAdapter().getCount() > 0) bunk.showDropDown();
        });
        add(stationColumn, stationBox, 4);
        add(page, required, 8);
        refreshStations();

        optionalToggle = action("+ Fuel type or odometer (optional)", 13, GREEN, Color.TRANSPARENT, 8, 42);
        optionalToggle.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        optionalToggle.setPadding(0, 0, 0, 0);
        optionalToggle.setOnClickListener(view -> setOptionsVisible(options.getVisibility() != View.VISIBLE, true));
        add(page, optionalToggle, 0);
        options = row();
        type = field(pairColumn(options, false), "FUEL TYPE", "Power 95", InputType.TYPE_CLASS_TEXT, 120);
        odometer = field(pairColumn(options, true), "ODOMETER KM", "12180", decimal, 16);
        add(page, options, 0);
        setOptionsVisible(false, false);

        FrameLayout saveArea = new FrameLayout(this);
        save = action("Save fill-up", 16, Color.WHITE, GREEN, 14, 52);
        save.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        saveArea.addView(save, new FrameLayout.LayoutParams(-1, -2));
        save.setOnClickListener(view -> saveEntry());
        spinner = new ProgressBar(this);
        spinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        spinner.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams indicator = new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.END | Gravity.CENTER_VERTICAL);
        indicator.setMarginEnd(dp(18));
        saveArea.addView(spinner, indicator);
        add(page, saveArea, 2);

        status = label("", 13, MUTED);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(page, status, 3);
        addRecentFillUp(page);
    }

    private void addRecentFillUp(LinearLayout page) {
        recentCard = column();
        divider(recentCard, 0);
        recentHeading = fieldLabel("");
        add(recentCard, recentHeading, 8);
        recentDistance = label("", 22, GREEN);
        add(recentCard, recentDistance, 2);
        recentDetails = label("", 13, MUTED);
        add(recentCard, recentDetails, 2);
        add(page, recentCard, 9);
        recentCard.setOnClickListener(view -> syncLatest(true));
        refreshRecentFillUp();
    }

    private void refreshRecentFillUp() {
        try {
            JSONObject entry = new JSONObject(prefs.getString("recentFillUp", "{}"));
            double paid = entry.getDouble("amount");
            double unitPrice = entry.getDouble("price");
            double litres = paid / unitPrice;
            Locale locale = Locale.getDefault();
            double total = Double.longBitsToDouble(prefs.getLong("recentPredictedKm", Double.doubleToLongBits(Double.NaN)));
            double distance = Double.longBitsToDouble(prefs.getLong("recentDistanceKm", Double.doubleToLongBits(litres * 45)));
            boolean measured = prefs.getBoolean("recentMeasured", false);
            String dateText = displayDate(new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(entry.getString("date")));
            long savedAt = prefs.getLong("recentSavedAt", 0);
            String time = savedAt == 0 ? "" : " · " + new SimpleDateFormat("h:mm a", locale).format(new Date(savedAt));
            recentHeading.setText("LAST LOG · " + dateText + time);

            String metric = String.format(locale, "%,.1f km", Double.isNaN(total) ? distance : total);
            String caption = Double.isNaN(total) ? (measured ? "  from odometer" : "  estimated") :
                String.format(locale, "  predicted total (+%,.1f km)", distance);
            android.text.SpannableString summary = new android.text.SpannableString(metric + caption);
            summary.setSpan(new android.text.style.ForegroundColorSpan(MUTED), metric.length(), summary.length(), 0);
            summary.setSpan(new android.text.style.RelativeSizeSpan(0.60f), metric.length(), summary.length(), 0);
            summary.setSpan(new android.text.style.StyleSpan(Typeface.NORMAL), metric.length(), summary.length(), 0);
            summary.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), 0, metric.length(), 0);
            recentDistance.setText(summary);
            recentDetails.setText(String.format(locale, "₹%,.2f · %.2f L @ ₹%.2f/L · %s",
                paid, litres, unitPrice, measured ? "Odometer" : "Est. 45 km/L"));
            recentCard.setVisibility(View.VISIBLE);
        } catch (org.json.JSONException | java.text.ParseException missingEntry) {
            recentCard.setVisibility(View.GONE);
        }
    }

    private void setOptionsVisible(boolean visible, boolean animate) {
        if (animate) {
            android.transition.TransitionManager.beginDelayedTransition(page,
                new android.transition.AutoTransition().setDuration(160));
        }
        options.setVisibility(visible ? View.VISIBLE : View.GONE);
        optionalToggle.setText(visible ? "− Fuel type or odometer (optional)" : "+ Fuel type or odometer (optional)");
    }

    private void refreshStations() {
        java.util.ArrayList<String> stations = new java.util.ArrayList<>();
        try {
            org.json.JSONArray saved = new org.json.JSONArray(prefs.getString("stations", "[]"));
            for (int index = 0; index < saved.length(); index++) stations.add(saved.getString(index));
            JSONObject recent = new JSONObject(prefs.getString("recentFillUp", "{}"));
            String last = recent.optString("bunk");
            if (!last.isEmpty() && !stations.contains(last)) stations.add(last);
        } catch (org.json.JSONException ignored) { }
        bunk.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_dropdown_item_1line, stations));
    }

    private String stationHistory(String station) {
        org.json.JSONArray history = new org.json.JSONArray();
        history.put(station);
        try {
            org.json.JSONArray saved = new org.json.JSONArray(prefs.getString("stations", "[]"));
            for (int index = 0; index < saved.length() && history.length() < 12; index++) {
                String previous = saved.getString(index);
                if (!previous.equalsIgnoreCase(station)) history.put(previous);
            }
        } catch (org.json.JSONException ignored) { }
        return history.toString();
    }

    @Override protected void onResume() {
        super.onResume();
        refreshServiceCard();
        ServiceSchedule.schedule(this);
        syncLatest(false);
        updates.resume();
        syncServices(false);
    }

    @Override protected void onPause() {
        updates.pause();
        super.onPause();
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == 81) {
            refreshServiceCard();
            ServiceSchedule.schedule(this);
        }
    }

    private void enableReminders() {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED &&
            (!prefs.getBoolean("servicePermissionAsked", false) ||
                shouldShowRequestPermissionRationale(android.Manifest.permission.POST_NOTIFICATIONS))) {
            prefs.edit().putBoolean("servicePermissionAsked", true).apply();
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 81);
        } else {
            android.content.Intent intent;
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                intent = new android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName());
            } else {
                intent = new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.parse("package:" + getPackageName()));
            }
            startActivity(intent);
        }
    }

    private void refreshServiceCard() {
        int index = ServiceSchedule.next(this);
        if (index < 0) {
            serviceLine.setText("All services checked off  ›");
            return;
        }
        ServiceSchedule.Visit visit = ServiceSchedule.VISITS[index];
        serviceLine.setText((visit.overdue() ? "Overdue " : "Next ") + visit.name +
            " · " + visit.km + " km (" + visit.shortDates() + ")  ›");
    }

    private void openChecklist() {
        String[] descriptions = new String[ServiceSchedule.VISITS.length];
        boolean[] checked = new boolean[descriptions.length];
        for (int index = 0; index < descriptions.length; index++) {
            ServiceSchedule.Visit visit = ServiceSchedule.VISITS[index];
            descriptions[index] = visit.name + " · " + visit.type + "\n" +
                visit.dates() + "\n" + visit.km + " km";
            String recordedDate = ServiceSchedule.detail(this, index, "date");
            if (!recordedDate.isEmpty()) {
                descriptions[index] += "\nRecorded " + recordedDate + " · " +
                    ServiceSchedule.detail(this, index, "km") + " km · ₹" +
                    ServiceSchedule.detail(this, index, "amount");
            }
            if (!ServiceSchedule.detail(this, index, "pending").isEmpty()) {
                descriptions[index] += "\nWaiting to sync to Google Sheets";
            }
            checked[index] = ServiceSchedule.completed(this, index);
        }
        AlertDialog.Builder checklist = new AlertDialog.Builder(this).setTitle("Service checklist")
            .setMultiChoiceItems(descriptions, checked, (dialog, index, done) -> {
                if (!ServiceSchedule.setCompleted(this, index, done)) {
                    ((AlertDialog) dialog).getListView().setItemChecked(index, !done);
                    android.widget.Toast.makeText(this, "Could not save the service status.", android.widget.Toast.LENGTH_SHORT).show();
                }
                refreshServiceCard();
            })
            .setPositiveButton("Close", null)
            .setNegativeButton("Record service", (dialog, which) -> chooseServiceToRecord());
        if (!ServiceSchedule.canNotify(this)) {
            checklist.setNeutralButton("Enable reminders", (dialog, which) -> enableReminders());
        }
        checklist.show();
    }

    private void chooseServiceToRecord() {
        String[] names = new String[ServiceSchedule.VISITS.length];
        for (int index = 0; index < names.length; index++) {
            names[index] = ServiceSchedule.VISITS[index].name;
        }
        new AlertDialog.Builder(this).setTitle("Choose a service")
            .setItems(names, (dialog, index) -> serviceRecordDialog(index))
            .setNegativeButton("Back", (dialog, which) -> openChecklist()).show();
    }

    private void serviceRecordDialog(int index) {
        Calendar serviceDate = Calendar.getInstance();
        SimpleDateFormat storedDate = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        String previousDate = ServiceSchedule.detail(this, index, "date");
        if (!previousDate.isEmpty()) {
            try {
                serviceDate.setTime(storedDate.parse(previousDate));
            } catch (java.text.ParseException ignored) { }
        }

        LinearLayout panel = column();
        panel.setPadding(dp(22), dp(8), dp(22), dp(8));
        add(panel, fieldLabel("SERVICE DATE"), 0);
        Button dateButton = action(displayDate(serviceDate.getTime()), 15, INK, FILL, 12, 44);
        add(panel, dateButton, 4);
        dateButton.setOnClickListener(view -> {
            DatePickerDialog picker = new DatePickerDialog(this, (widget, year, month, day) -> {
                serviceDate.set(year, month, day);
                dateButton.setText(displayDate(serviceDate.getTime()));
            }, serviceDate.get(Calendar.YEAR), serviceDate.get(Calendar.MONTH),
                serviceDate.get(Calendar.DAY_OF_MONTH));
            picker.getDatePicker().setMaxDate(System.currentTimeMillis());
            picker.show();
        });

        LinearLayout readings = row();
        int decimal = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL;
        EditText km = field(pairColumn(readings, false), "ODOMETER KM", "750", decimal, 16);
        EditText paid = field(pairColumn(readings, true), "AMOUNT PAID (₹)", "0.00", decimal, 16);
        add(panel, readings, 12);
        km.setText(ServiceSchedule.detail(this, index, "km"));
        paid.setText(ServiceSchedule.detail(this, index, "amount"));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(panel);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(ServiceSchedule.VISITS[index].name)
            .setView(scroll).setNegativeButton("Back", (window, which) -> chooseServiceToRecord())
            .setPositiveButton("Save service", null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            Double reading = number(km, 0);
            Double amountPaid = number(paid, 0);
            if (reading == null || amountPaid == null) return;
            if (!ServiceSchedule.record(this, index, storedDate.format(serviceDate.getTime()),
                reading.toString(), amountPaid.toString())) {
                android.widget.Toast.makeText(this, "Could not save service details.", android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            dialog.dismiss();
            refreshServiceCard();
            openChecklist();
            syncServices(true);
        });
    }

    private void syncServices(boolean report) {
        if (syncingService) return;
        if (!connected()) {
            if (report) serviceMessage("Saved on your phone. Connect Google Sheets to sync.");
            return;
        }
        int index = 0;
        while (index < ServiceSchedule.VISITS.length &&
            ServiceSchedule.detail(this, index, "pending").isEmpty()) index++;
        if (index == ServiceSchedule.VISITS.length) return;

        final int service = index;
        String revision = ServiceSchedule.detail(this, service, "pending");
        String date = ServiceSchedule.detail(this, service, "date");
        String odometer = ServiceSchedule.detail(this, service, "km");
        String amount = ServiceSchedule.detail(this, service, "amount");
        String url = prefs.getString("url", "");
        String key = prefs.getString("key", "");
        syncingService = true;
        new Thread(() -> {
            try {
                JSONObject result = send(url, new JSONObject().put("action", "recordService")
                    .put("service", service + 1).put("date", date).put("odometer", Double.parseDouble(odometer))
                    .put("amount", Double.parseDouble(amount)).put("key", key));
                runOnUiThread(() -> {
                    syncingService = false;
                    if (isFinishing() || isDestroyed()) return;
                    if (!url.equals(prefs.getString("url", ""))) {
                        syncServices(report);
                        return;
                    }
                    if (result.optBoolean("ok") && result.optBoolean("serviceSaved")) {
                        ServiceSchedule.synced(this, service, revision);
                        if (report) serviceMessage("Service saved to Google Sheets.");
                        syncServices(false);
                    } else {
                        String error = result.optString("error", "Update the deployed Apps Script to sync services.");
                        if (report) serviceMessage("Saved on your phone. " + error);
                    }
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    syncingService = false;
                    if (report && !isFinishing() && !isDestroyed()) {
                        serviceMessage("Saved on your phone. Pitstop will retry when reopened.");
                    }
                });
            }
        }, "pitstop-services").start();
    }

    private void serviceMessage(String message) {
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_LONG).show();
    }

    private void refreshFuelReserve() {
        if (!prefs.contains("reserveFuel")) {
            reserveLine.setText("Set up 1 L fuel reserve  ›");
            return;
        }
        double fuel = Double.parseDouble(prefs.getString("reserveFuel", "0"));
        double start = Double.parseDouble(prefs.getString("reserveStartKm", "0"));
        double current = Double.parseDouble(prefs.getString("reserveCurrentKm", "0"));
        double remaining = estimatedFuelRemaining(fuel, start, current);
        String prefix = remaining <= 1.0 ? "Refuel soon · " : "Fuel reserve · ";
        reserveLine.setText(String.format(Locale.getDefault(), "%s%.2f L est. at %s km  ›",
            prefix, remaining, java.text.NumberFormat.getNumberInstance().format(current)));
        reserveLine.setTextColor(remaining <= 1.0 ? INK : MUTED);
    }

    static double estimatedFuelRemaining(double fuel, double startKm, double currentKm) {
        return Math.max(0, fuel - (currentKm - startKm) / 45.0);
    }

    private void openFuelReserve() {
        LinearLayout panel = column();
        panel.setPadding(dp(22), dp(8), dp(22), dp(8));
        int decimal = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL;
        EditText fuel = field(panel, "STARTING FUEL (L)", "Litres in tank at starting reading", decimal, 16);
        LinearLayout readings = row();
        EditText start = field(pairColumn(readings, false), "STARTING KM", "528", decimal, 16);
        EditText current = field(pairColumn(readings, true), "CURRENT KM", "550", decimal, 16);
        add(panel, readings, 12);
        add(panel, label("Use a known fuel level and its odometer reading. After refuelling, update the starting values. Estimates use 45 km/L.", 13, MUTED), 12);
        fuel.setText(prefs.getString("reserveFuel", ""));
        start.setText(prefs.getString("reserveStartKm", ""));
        current.setText(prefs.getString("reserveCurrentKm", ""));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(panel);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("1 L fuel reserve").setView(scroll)
            .setNegativeButton("Cancel", null).setPositiveButton("Update estimate", null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            Double litres = number(fuel, 0);
            Double startKm = number(start, 0);
            Double currentKm = number(current, 0);
            if (litres == null || startKm == null || currentKm == null) return;
            if (currentKm < startKm) {
                current.setError("Enter a reading at or above the starting km.");
                return;
            }
            boolean saved = prefs.edit().putString("reserveFuel", litres.toString())
                .putString("reserveStartKm", startKm.toString())
                .putString("reserveCurrentKm", currentKm.toString()).commit();
            if (saved) {
                dialog.dismiss();
                refreshFuelReserve();
            } else {
                android.widget.Toast.makeText(this, "Could not save the fuel estimate.", android.widget.Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void settings() {
        LinearLayout panel = column();
        panel.setPadding(dp(22), dp(4), dp(22), dp(4));
        LinearLayout resources = row();
        Button guide = action("Setup guide ↗", 14, GREEN, Color.TRANSPARENT, 8, 48);
        Button template = action("Excel template ↗", 14, GREEN, Color.TRANSPARENT, 8, 48);
        guide.setOnClickListener(view -> openResource("https://github.com/Naeem-Feb17/PitStop#setup"));
        template.setOnClickListener(view -> openResource(
            "https://raw.githubusercontent.com/Naeem-Feb17/PitStop/main/templates/Pitstop.xlsx"));
        resources.addView(guide, new LinearLayout.LayoutParams(0, -2, 1));
        resources.addView(template, new LinearLayout.LayoutParams(0, -2, 1));
        add(panel, resources, 0);
        EditText url = field(panel, "Apps Script web app URL", "https://script.google.com/macros/s/…/exec",
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI, 400);
        panel.addView(new View(this), new LinearLayout.LayoutParams(1, dp(10)));
        EditText key = field(panel, "Access key", "From the Apps Script execution log",
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, 100);
        url.setText(prefs.getString("url", ""));
        key.setText(prefs.getString("key", ""));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(panel);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Connect Google Sheet")
            .setView(scroll).setNegativeButton("Cancel", null)
            .setNeutralButton("Check updates", (window, which) -> updates.check(true))
            .setPositiveButton("Connect", null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String address = url.getText().toString().trim();
            String accessKey = key.getText().toString().trim();
            if (!address.matches("https://script\\.google\\.com/macros/s/[A-Za-z0-9_-]+/exec")) {
                url.setError("Paste the deployment URL ending in /exec.");
                return;
            }
            if (pending != null && !address.equals(prefs.getString("url", ""))) {
                url.setError("Finish the pending save before switching the sheet.");
                return;
            }
            if (!accessKey.matches("[a-fA-F0-9]{64}")) {
                key.setError("Paste the 64-character access key from setup.");
                return;
            }
            dialog.dismiss();
            JSONObject check = new JSONObject();
            try { check.put("action", "check"); } catch (Exception error) { throw new IllegalStateException(error); }
            submit(address, accessKey, check, true);
        });
    }

    private void openResource(String address) {
        try {
            startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                android.net.Uri.parse(address)));
        } catch (android.content.ActivityNotFoundException error) {
            android.widget.Toast.makeText(this, "Open github.com/Naeem-Feb17/PitStop in a browser.",
                android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private void saveEntry() {
        if (sending || savedLabel != null) return;
        if (!connected()) {
            settings();
            return;
        }
        if (pending == null) {
            Double paid = number(amount, 0.01);
            Double reading = odometer.length() == 0 ? null : number(odometer, 0);
            if (odometer.length() > 0 && reading == null) {
                setOptionsVisible(true, false);
                return;
            }
            Double unitPrice = number(price, 0.01);
            String station = bunk.getText().toString().trim();
            if (station.isEmpty()) bunk.setError("Enter the petrol station.");
            int year = selected.get(Calendar.YEAR);
            if (year < 2000 || year > 2099) {
                showStatus("Choose a date between 2000 and 2099.");
                return;
            }
            if (paid == null || unitPrice == null || station.isEmpty()) return;
            try {
                JSONObject entry = new JSONObject();
                entry.put("id", UUID.randomUUID().toString());
                entry.put("date", dateValue());
                entry.put("amount", paid);
                entry.put("price", unitPrice);
                entry.put("bunk", station);
                entry.put("type", type.getText().toString().trim());
                entry.put("full", full);
                if (reading != null) entry.put("odometer", reading);
                if (!prefs.edit().putString("pending", entry.toString()).commit()) {
                    showStatus("The phone could not store this entry. Try again.");
                    return;
                }
                pending = entry;
            } catch (Exception error) {
                showStatus("This entry could not be prepared. Check the form and try again.");
                return;
            }
        }
        keyboard().hideSoftInputFromWindow(save.getWindowToken(), 0);
        submit(prefs.getString("url", ""), prefs.getString("key", ""), pending, false);
    }

    private void syncLatest(boolean manual) {
        if (!connected() || sending) return;
        int revision = ++latestRequest;
        String url = prefs.getString("url", "");
        String key = prefs.getString("key", "");
        new Thread(() -> {
            try {
                JSONObject result = send(url, new JSONObject().put("action", "latest").put("key", key));
                runOnUiThread(() -> {
                    if (revision != latestRequest || isFinishing() || isDestroyed()) return;
                    if (!result.optBoolean("ok") || !result.has("entry")) {
                        if (manual) showStatus("Could not refresh Last log. Check your deployed Apps Script.");
                        return;
                    }
                    JSONObject entry = result.optJSONObject("entry");
                    SharedPreferences.Editor edits = prefs.edit().remove("recentSavedAt");
                    if (entry == null) {
                        if (!result.isNull("entry")) return;
                        edits.remove("recentFillUp").remove("recentPredictedKm")
                            .remove("recentDistanceKm").remove("recentMeasured");
                    } else {
                        try {
                            JSONObject cached = new JSONObject(prefs.getString("recentFillUp", "{}"));
                            String id = entry.optString("id");
                            if (!id.isEmpty() && id.equals(cached.optString("id"))) {
                                edits.putLong("recentSavedAt", prefs.getLong("recentSavedAt", 0));
                            }
                        } catch (org.json.JSONException ignored) { }
                        storeRecent(edits, entry, result);
                    }
                    if (edits.commit()) {
                        refreshRecentFillUp();
                        if (manual) showStatus("Last log refreshed.");
                    }
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (manual && revision == latestRequest && !isFinishing() && !isDestroyed()) {
                        showStatus("Could not refresh Last log. Try again when online.");
                    }
                });
            }
        }, "pitstop-latest").start();
    }

    private void submit(String url, String key, JSONObject payload, boolean checking) {
        ++latestRequest;
        sending = true;
        savingEntry = !checking;
        updateControls();
        showStatus(checking ? "Checking the connection…" : "");
        new Thread(() -> {
            JSONObject result;
            try {
                JSONObject request = new JSONObject(payload.toString());
                request.put("key", key);
                String id = request.optString("id");
                if (request.has("odometer") && !id.equals(prefs.getString("odometerCheckedEntry", ""))) {
                    JSONObject check = send(url, new JSONObject().put("key", key).put("action", "check"));
                    if (!check.optBoolean("odometerSupported")) {
                        runOnUiThread(() -> releasePendingForEdit(check.optString("error",
                            "Update the deployed Apps Script to save odometer readings, or clear the odometer and save.")));
                        return;
                    }
                    if (!prefs.edit().putString("odometerCheckedEntry", id).commit()) {
                        runOnUiThread(() -> finishRequest("Could not prepare the odometer entry. Tap Retry save."));
                        return;
                    }
                }
                result = send(url, request);
            } catch (Exception error) {
                runOnUiThread(() -> finishRequest("Could not reach the sheet. Check your connection and try again."));
                return;
            }
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (!result.optBoolean("ok")) {
                    String error = result.optString("error", "The sheet did not accept the request.");
                    if (result.optBoolean("editEntry")) releasePendingForEdit(error);
                    else finishRequest(error);
                    return;
                }
                if (checking) {
                    boolean stored = prefs.edit().putString("url", url).putString("key", key).commit();
                    finishRequest(stored ? "Connected to Google Sheets." : "Could not store the connection on this phone.");
                    if (stored) {
                        syncLatest(false);
                        syncServices(false);
                    }
                } else {
                    finishSave(payload, result);
                }
            });
        }, "petrol-sheet").start();
    }

    private JSONObject send(String address, JSONObject payload) throws Exception {
        URL url = new URL(address);
        byte[] data = payload.toString().getBytes(StandardCharsets.UTF_8);
        for (int hop = 0; hop < 4; hop++) {
            HttpURLConnection request = (HttpURLConnection) url.openConnection();
            try {
                request.setInstanceFollowRedirects(false);
                request.setConnectTimeout(12000);
                request.setReadTimeout(20000);
                if (hop == 0) {
                    request.setRequestMethod("POST");
                    request.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                    request.setDoOutput(true);
                    request.setFixedLengthStreamingMode(data.length);
                    try (java.io.OutputStream out = request.getOutputStream()) { out.write(data); }
                }
                int statusCode = request.getResponseCode();
                if (statusCode == 301 || statusCode == 302 || statusCode == 303) {
                    String location = request.getHeaderField("Location");
                    if (location == null) throw new java.io.IOException();
                    URL next = new URL(url, location);
                    if (!"https".equals(next.getProtocol()) || !"script.googleusercontent.com".equals(next.getHost())
                        || next.getUserInfo() != null || (next.getPort() != -1 && next.getPort() != 443)) {
                        return new JSONObject().put("error", "Check that the Apps Script web app is deployed for Anyone.");
                    }
                    url = next;
                    continue;
                }
                String contentType = request.getContentType();
                if (statusCode != 200 || contentType == null || !contentType.startsWith("application/json")) {
                    return new JSONObject().put("error", "Check the /exec URL and the web app’s deployment access.");
                }
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(request.getInputStream(), StandardCharsets.UTF_8))) {
                    char[] buffer = new char[1024];
                    StringBuilder body = new StringBuilder();
                    int size;
                    while ((size = reader.read(buffer)) != -1 && body.length() < 4096) body.append(buffer, 0, size);
                    return new JSONObject(body.toString());
                }
            } finally {
                request.disconnect();
            }
        }
        throw new java.io.IOException("Too many redirects");
    }

    private void storeRecent(SharedPreferences.Editor edits, JSONObject entry, JSONObject result) {
        double estimate = entry.optDouble("amount") / entry.optDouble("price") * 45;
        edits.putString("recentFillUp", entry.toString())
            .putLong("recentPredictedKm", Double.doubleToLongBits(result.optDouble("predictedKm")))
            .putLong("recentDistanceKm", Double.doubleToLongBits(result.optDouble("distanceKm", estimate)))
            .putBoolean("recentMeasured", result.optBoolean("odometerUsed"));
    }

    private void finishSave(JSONObject payload, JSONObject result) {
        SharedPreferences.Editor edits = prefs.edit().remove("pending").remove("odometerCheckedEntry")
            .putString("lastPrice", price.getText().toString())
            .putString("stations", stationHistory(payload.optString("bunk")))
            .putLong("recentSavedAt", System.currentTimeMillis());
        storeRecent(edits, payload, result);
        if (payload.optBoolean("full")) edits.putString("lastFullAmount", payload.optString("amount"));
        if (!edits.commit()) {
            finishRequest("The sheet saved this entry. Tap Retry save to clear it from this phone.");
            return;
        }
        pending = null;
        savedLabel = "✓ Saved to row " + result.optInt("row");
        finishRequest("");
        save.announceForAccessibility(savedLabel);
        refreshRecentFillUp();
        refreshStations();
        save.postDelayed(() -> {
            if (isFinishing() || isDestroyed()) return;
            savedLabel = null;
            amount.setText("");
            odometer.setText("");
            full = false;
            fullChip.setSelected(false);
            setOptionsVisible(false, true);
            updateControls();
        }, 2000);
    }

    private void releasePendingForEdit(String message) {
        if (isFinishing() || isDestroyed()) return;
        if (prefs.edit().remove("pending").remove("odometerCheckedEntry").commit()) pending = null;
        finishRequest(message);
    }

    private void showStatus(String message) {
        status.setText(message);
        status.setVisibility(message.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void finishRequest(String message) {
        if (isFinishing() || isDestroyed()) return;
        sending = false;
        savingEntry = false;
        showStatus(message);
        updateControls();
    }

    private void updateControls() {
        connection.setEnabled(!sending);
        connection.setText(connected() ? "● Sheet" : "○ Sheet");
        connection.setTextColor(connected() ? GREEN : MUTED);
        connection.setContentDescription(connected() ? "Google Sheet connected. Open connection settings" :
            "Google Sheet disconnected. Open connection settings");
        boolean editable = !sending && pending == null && savedLabel == null;
        for (View field : new View[]{date, amount, price, bunk, stationsMenu, type, odometer, optionalToggle, fullChip}) {
            field.setEnabled(editable);
        }
        LinearLayout chips = (LinearLayout) fullChip.getParent();
        for (int index = 0; index < chips.getChildCount(); index++) chips.getChildAt(index).setEnabled(editable);
        save.setEnabled(!sending && savedLabel == null);
        save.setText(savedLabel != null ? savedLabel :
            savingEntry ? "Saving…" : pending == null ? "Save fill-up" : "Retry save");
        spinner.setVisibility(savingEntry ? View.VISIBLE : View.GONE);
    }

    private boolean connected() {
        return prefs.contains("url") && prefs.contains("key");
    }

    private String dateValue() {
        return String.format(Locale.US, "%04d-%02d-%02d", selected.get(Calendar.YEAR),
            selected.get(Calendar.MONTH) + 1, selected.get(Calendar.DAY_OF_MONTH));
    }

    private Double number(EditText input, double min) {
        try {
            double value = Double.parseDouble(input.getText().toString().trim().replace(',', '.'));
            if (value >= min && value <= 10000000) return value;
        } catch (NumberFormatException ignored) { }
        input.setError("Enter a number from " + (min == 0 ? "0" : "0.01") + " to 10,000,000.");
        return null;
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private String displayDate(Date date) {
        return new SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(date);
    }

    private InputMethodManager keyboard() {
        return (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private LinearLayout pairColumn(LinearLayout row, boolean second) {
        LinearLayout column = column();
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        if (second) params.setMarginStart(dp(12));
        row.addView(column, params);
        return column;
    }

    private void addChip(LinearLayout row, Button chip, int index) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        if (index > 0) params.setMarginStart(dp(6));
        row.addView(chip, params);
    }

    private void divider(LinearLayout container, int gap) {
        View line = new View(this);
        line.setBackgroundColor(DIVIDER);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(1));
        params.topMargin = dp(gap);
        container.addView(line, params);
    }

    private TextView label(String text, int size, int color) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setFontFeatureSettings("tnum");
        view.setIncludeFontPadding(false);
        return view;
    }

    private TextView fieldLabel(String text) {
        TextView view = label(text, 11, MUTED);
        view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        view.setLetterSpacing(0.06f);
        return view;
    }

    private Button action(String text, int size, int color, int fill, int radius, int height) {
        Button view = new Button(this);
        view.setText(text);
        view.setAllCaps(false);
        view.setTextSize(size);
        view.setMinHeight(dp(height));
        view.setMinimumHeight(dp(height));
        view.setMinWidth(0);
        view.setMinimumWidth(0);
        view.setPadding(dp(10), dp(3), dp(10), dp(3));
        view.setTextColor(color);
        view.setFontFeatureSettings("tnum");
        view.setStateListAnimator(null);
        android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{android.R.attr.state_selected}, shape(0xffc9dfce, radius));
        states.addState(new int[0], shape(fill, radius));
        view.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x241b5e3a), states, shape(Color.WHITE, radius)));
        return view;
    }

    private EditText field(LinearLayout panel, String title, String hint, int inputType, int limit) {
        TextView name = fieldLabel(title);
        add(panel, name, 0);
        EditText input = new EditText(this);
        configureInput(input, hint, inputType, limit);
        name.setLabelFor(input.getId());
        add(panel, input, 4);
        return input;
    }

    private void configureInput(EditText input, String hint, int inputType, int limit) {
        input.setId(View.generateViewId());
        input.setSingleLine(true);
        input.setTextColor(INK);
        input.setHintTextColor(MUTED);
        input.setTextSize(16);
        input.setHint(hint);
        input.setInputType(inputType);
        input.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        input.setFontFeatureSettings("tnum");
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        input.setMinHeight(dp(44));
        input.setPadding(dp(12), dp(5), dp(12), dp(5));
        input.setBackground(shape(FILL, 12));
    }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(radius));
        return background;
    }

    private void add(LinearLayout parent, View child, int gap) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(gap);
        parent.addView(child, params);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
