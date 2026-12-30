package app.petrollog;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.Locale;

public final class ServiceSchedule extends BroadcastReceiver {
    static final String CHANNEL = "service-reminders";
    private static final String ALARM = "app.petrollog.SERVICE_REMINDER";
    private static final int REMINDER_ID = 81;
    static final Visit[] VISITS = {
        new Visit("1st", 2026, 12, 23, 2027, 1, 7, "750–1,000", "Free"),
        new Visit("2nd", 2027, 3, 23, 2027, 4, 7, "3,500–4,000", "Free"),
        new Visit("3rd", 2027, 7, 21, 2027, 8, 5, "7,500–8,000", "Free"),
        new Visit("4th", 2027, 11, 23, 2027, 12, 8, "11,500–12,000", "Free"),
        new Visit("5th", 2028, 3, 22, 2028, 4, 6, "15,500–16,000", "Paid"),
        new Visit("6th", 2028, 7, 20, 2028, 8, 4, "19,500–20,000", "Paid"),
        new Visit("7th", 2028, 11, 17, 2028, 12, 2, "23,500–24,000", "Paid")
    };

    static final class Visit {
        final String name;
        final String km;
        final String type;
        private final int year, month, day, endYear, endMonth, endDay;

        Visit(String ordinal, int year, int month, int day, int endYear, int endMonth,
              int endDay, String km, String type) {
            name = ordinal + " service";
            this.year = year;
            this.month = month;
            this.day = day;
            this.endYear = endYear;
            this.endMonth = endMonth;
            this.endDay = endDay;
            this.km = km;
            this.type = type;
        }

        long reminderTime() {
            return new GregorianCalendar(year, month - 1, day, 9, 0).getTimeInMillis();
        }

        boolean overdue() {
            Calendar end = new GregorianCalendar(endYear, endMonth - 1, endDay);
            end.add(Calendar.DAY_OF_MONTH, 1);
            return System.currentTimeMillis() >= end.getTimeInMillis();
        }

        String shortDates() {
            SimpleDateFormat format = new SimpleDateFormat("d MMM", Locale.getDefault());
            return format.format(new GregorianCalendar(year, month - 1, day).getTime()) + " – " +
                format.format(new GregorianCalendar(endYear, endMonth - 1, endDay).getTime());
        }

        String dates() {
            SimpleDateFormat format = new SimpleDateFormat("d MMM yyyy", Locale.getDefault());
            return format.format(new GregorianCalendar(year, month - 1, day).getTime()) + " – " +
                format.format(new GregorianCalendar(endYear, endMonth - 1, endDay).getTime());
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("services", Context.MODE_PRIVATE);
    }

    static boolean completed(Context context, int index) {
        return prefs(context).getBoolean("done_" + index, false);
    }

    static int next(Context context) {
        for (int index = 0; index < VISITS.length; index++) {
            if (!completed(context, index)) return index;
        }
        return -1;
    }

    static String detail(Context context, int index, String field) {
        return prefs(context).getString("service_" + index + "_" + field, "");
    }

    static boolean record(Context context, int index, String date, String km, String amount) {
        SharedPreferences.Editor edits = prefs(context).edit()
            .putString("service_" + index + "_date", date)
            .putString("service_" + index + "_km", km)
            .putString("service_" + index + "_amount", amount)
            .putString("service_" + index + "_pending", java.util.UUID.randomUUID().toString());
        return saveCompletion(context, index, true, edits);
    }

    static void synced(Context context, int index, String revision) {
        if (revision.equals(detail(context, index, "pending"))) {
            prefs(context).edit().remove("service_" + index + "_pending").apply();
        }
    }

    static boolean setCompleted(Context context, int index, boolean done) {
        return saveCompletion(context, index, done, prefs(context).edit());
    }

    private static boolean saveCompletion(Context context, int index, boolean done, SharedPreferences.Editor edits) {
        int prev = next(context);
        edits.putBoolean("done_" + index, done);
        if (completed(context, index) != done) edits.remove("notified_" + index);
        if (!edits.commit()) return false;
        if (prev != next(context)) context.getSystemService(NotificationManager.class).cancel(REMINDER_ID);
        schedule(context);
        return true;
    }

    static boolean canNotify(Context context) {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        if (Build.VERSION.SDK_INT >= 24) {
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            if (!manager.areNotificationsEnabled()) return false;
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationChannel channel = manager.getNotificationChannel(CHANNEL);
                if (channel != null && channel.getImportance() == NotificationManager.IMPORTANCE_NONE) return false;
            }
        }
        return true;
    }

    static void schedule(Context context) {
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        PendingIntent alarm = PendingIntent.getBroadcast(context, 0,
            new Intent(context, ServiceSchedule.class).setAction(ALARM),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        alarms.cancel(alarm);
        int index = next(context);
        if (index < 0 || !canNotify(context) || prefs(context).getBoolean("notified_" + index, false)) return;
        long time = VISITS[index].reminderTime();
        if (time <= System.currentTimeMillis()) {
            notifyVisit(context, index);
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, alarm);
        }
    }

    @Override public void onReceive(Context context, Intent intent) {
        schedule(context);
    }

    private static void notifyVisit(Context context, int index) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        Notification.Builder notification;
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(new NotificationChannel(CHANNEL, "Service reminders",
                NotificationManager.IMPORTANCE_DEFAULT));
            notification = new Notification.Builder(context, CHANNEL);
        } else {
            notification = new Notification.Builder(context).setDefaults(Notification.DEFAULT_ALL);
        }
        PendingIntent open = PendingIntent.getActivity(context, 0,
            new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Visit visit = VISITS[index];
        String detail = visit.dates() + " · " + visit.km + " km";
        manager.notify(REMINDER_ID, notification.setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(visit.name + (visit.overdue() ? " window ended" : " is due"))
            .setContentText(detail).setStyle(new Notification.BigTextStyle().bigText(detail))
            .setContentIntent(open).setAutoCancel(true).build());
        prefs(context).edit().putBoolean("notified_" + index, true).apply();
    }
}
