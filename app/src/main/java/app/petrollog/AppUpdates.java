package app.petrollog;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Toast;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Arrays;
import org.json.JSONArray;
import org.json.JSONObject;

final class AppUpdates {
    private static final String RELEASES = "https://api.github.com/repos/Naeem-Feb17/PitStop/releases/latest";
    private static final String DOWNLOADS = "https://raw.githubusercontent.com/Naeem-Feb17/PitStop/apk-downloads/";
    private static final String MIME = "application/vnd.android.package-archive";
    private static final String APK = "pitstop-update.apk";
    private final Activity activity;
    private final SharedPreferences prefs;
    private final DownloadManager downloads;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable poll = this::checkDownload;
    private boolean active;
    private boolean checked;
    private boolean checking;
    private boolean waitingForPermission;

    AppUpdates(Activity activity) {
        this.activity = activity;
        prefs = activity.getSharedPreferences("updates", Activity.MODE_PRIVATE);
        downloads = activity.getSystemService(DownloadManager.class);
    }

    void resume() {
        active = true;
        if (prefs.contains("download")) {
            checkDownload();
        } else if (!checked) {
            check(false);
        }
    }

    void pause() {
        active = false;
        handler.removeCallbacks(poll);
    }

    void check(boolean manual) {
        if (prefs.contains("download")) {
            checkDownload();
            if (manual && prefs.contains("download") && !waitingForPermission) {
                toast("Pitstop update download in progress.");
            }
            return;
        }
        if (checking) return;
        checking = true;
        checked = true;
        new Thread(() -> {
            try {
                String installed = activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0).versionName;
                Update update = findUpdate(installed);
                activity.runOnUiThread(() -> {
                    checking = false;
                    if (!active || activity.isFinishing()) {
                        checked = false;
                        return;
                    }
                    if (update != null) {
                        new AlertDialog.Builder(activity).setTitle("Pitstop update available")
                            .setMessage("Version " + update.version + " is ready to download.")
                            .setNegativeButton("Later", null)
                            .setPositiveButton("Update", (dialog, which) -> download(update.asset)).show();
                    } else if (manual) {
                        toast("Pitstop " + installed + " is up to date.");
                    }
                });
            } catch (Exception error) {
                activity.runOnUiThread(() -> {
                    checking = false;
                    checked = false;
                    if (active && manual) toast("Could not check for updates. Try again online.");
                });
            }
        }, "pitstop-update-check").start();
    }

    private static final class Update {
        final String version;
        final Uri asset;

        Update(String version, Uri asset) {
            this.version = version;
            this.asset = asset;
        }
    }

    private Update findUpdate(String installed) throws Exception {
        // Some signed builds are distributed from the downloads branch only.
        try {
            String json = fetch(RELEASES, "application/vnd.github+json", 262144);
            if (!json.isEmpty()) {
                JSONObject release = new JSONObject(json);
                String tag = release.optString("tag_name");
                if (newer(tag, installed)) {
                    Uri asset = findAsset(release, tag);
                    if (asset != null) return new Update(tag, asset);
                }
            }
        } catch (java.io.IOException | org.json.JSONException unavailable) {
            // The public GitHub API can be rate limited. Try the signed build channel.
        }
        String version = fetch(DOWNLOADS + "version.txt", "text/plain", 32).trim();
        if (!version.matches("[0-9]{1,5}\\.[0-9]{1,5}(\\.[0-9]{1,5})?")) {
            throw new java.io.IOException("Invalid Pitstop version.");
        }
        return newer(version, installed)
            ? new Update(version, Uri.parse(DOWNLOADS + "Pitstop-" + version + ".apk")) : null;
    }

    private String fetch(String address, String accept, int limit) throws java.io.IOException {
        HttpURLConnection request = (HttpURLConnection) new URL(address).openConnection();
        try {
            request.setConnectTimeout(8000);
            request.setReadTimeout(10000);
            request.setInstanceFollowRedirects(false);
            request.setRequestProperty("Accept", accept);
            int status = request.getResponseCode();
            if (status == 404 && RELEASES.equals(address)) return "";
            if (status != 200) throw new java.io.IOException("Release request failed.");
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    request.getInputStream(), StandardCharsets.UTF_8))) {
                StringBuilder data = new StringBuilder();
                char[] buffer = new char[4096];
                for (int count; (count = reader.read(buffer)) != -1;) {
                    data.append(buffer, 0, count);
                    if (data.length() > limit) throw new java.io.IOException("Update response is too large.");
                }
                return data.toString();
            }
        } finally {
            request.disconnect();
        }
    }

    static boolean newer(String candidate, String installed) {
        if (candidate == null || installed == null ||
            !candidate.matches("[vV]?[0-9]{1,5}\\.[0-9]{1,5}(\\.[0-9]{1,5})?") ||
            !installed.matches("[0-9]{1,5}\\.[0-9]{1,5}(\\.[0-9]{1,5})?")) return false;
        String[] left = candidate.replaceFirst("^[vV]", "").split("\\.");
        String[] right = installed.split("\\.");
        for (int index = 0; index < 3; index++) {
            int a = index < left.length ? Integer.parseInt(left[index]) : 0;
            int b = index < right.length ? Integer.parseInt(right[index]) : 0;
            if (a != b) return a > b;
        }
        return false;
    }

    private Uri findAsset(JSONObject release, String tag) throws org.json.JSONException {
        JSONArray assets = release.getJSONArray("assets");
        for (int index = 0; index < assets.length(); index++) {
            JSONObject asset = assets.getJSONObject(index);
            String name = asset.optString("name");
            if (!name.equals("Pitstop.apk") && !name.equals("Pitstop-" + tag.replaceFirst("^[vV]", "") + ".apk")) continue;
            String expected = "https://github.com/Naeem-Feb17/PitStop/releases/download/" + tag + "/" + name;
            if (expected.equals(asset.optString("browser_download_url"))) return Uri.parse(expected);
        }
        return null;
    }

    private void download(Uri source) {
        File file = apkFile();
        if (file.exists() && !file.delete()) {
            toast("Could not replace the previous update file.");
            return;
        }
        try {
            DownloadManager.Request request = new DownloadManager.Request(source)
                .setTitle("Pitstop update")
                .setMimeType(MIME)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setDestinationInExternalFilesDir(activity, Environment.DIRECTORY_DOWNLOADS, APK);
            long id = downloads.enqueue(request);
            prefs.edit().putLong("download", id).apply();
            checkDownload();
        } catch (RuntimeException error) {
            toast("Could not start the Pitstop update download.");
        }
    }

    private File apkFile() {
        return new File(activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), APK);
    }

    private void checkDownload() {
        handler.removeCallbacks(poll);
        if (!active || !prefs.contains("download")) return;
        long id = prefs.getLong("download", -1);
        try (Cursor result = downloads.query(new DownloadManager.Query().setFilterById(id))) {
            if (result == null || !result.moveToFirst()) {
                prefs.edit().remove("download").apply();
                return;
            }
            int status = result.getInt(result.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
            if (status == DownloadManager.STATUS_SUCCESSFUL) {
                openInstaller(id);
            } else if (status == DownloadManager.STATUS_FAILED) {
                prefs.edit().remove("download").apply();
                downloads.remove(id);
                toast("Download failed. Check for updates to retry.");
            } else {
                handler.postDelayed(poll, 750);
            }
        }
    }

    private void openInstaller(long id) {
        Uri content = downloads.getUriForDownloadedFile(id);
        if (content == null || !isExpectedUpdate()) {
            prefs.edit().remove("download").apply();
            downloads.remove(id);
            toast("That APK does not match your installed Pitstop.");
            return;
        }
        if (Build.VERSION.SDK_INT >= 26 && !activity.getPackageManager().canRequestPackageInstalls()) {
            if (waitingForPermission) {
                waitingForPermission = false;
                return;
            }
            waitingForPermission = true;
            activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + activity.getPackageName())));
            return;
        }
        waitingForPermission = false;
        prefs.edit().remove("download").apply();
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(content, MIME)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (RuntimeException error) {
            toast("Android could not open the update installer.");
        }
    }

    @SuppressWarnings("deprecation")
    private boolean isExpectedUpdate() {
        PackageManager packages = activity.getPackageManager();
        try {
            PackageInfo installed = packages.getPackageInfo(activity.getPackageName(), PackageManager.GET_SIGNATURES);
            PackageInfo update = packages.getPackageArchiveInfo(apkFile().getAbsolutePath(), PackageManager.GET_SIGNATURES);
            return update != null && installed.packageName.equals(update.packageName)
                && update.versionCode > installed.versionCode
                && installed.signatures != null && installed.signatures.length > 0 && update.signatures != null
                && new HashSet<>(Arrays.asList(installed.signatures))
                    .equals(new HashSet<>(Arrays.asList(update.signatures)));
        } catch (PackageManager.NameNotFoundException error) {
            return false;
        }
    }

    private void toast(String message) {
        Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
    }
}
