package com.rw6hhl.kommunalka;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.SecureRandom;
import java.util.Locale;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;

/** Проверка обновлений и скачивание APK из папки apk/ репозитория GitHub. */
public final class GitHubUpdater {
    private static final String OWNER = "rw6hhl";
    private static final String REPO = "utility-payments";
    private static final String API_CONTENTS = "https://api.github.com/repos/" + OWNER + "/" + REPO + "/contents/apk";
    private static final String RAW_BASE = "https://raw.githubusercontent.com/" + OWNER + "/" + REPO + "/main/apk/";

    private GitHubUpdater() {
    }

    public static class Result {
        public boolean ok;
        public String version = "";
        public String url = "";
        public String fileName = "";
        public String message = "";
    }

    public static String currentVersion(Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return info.versionName == null ? "V0.0" : info.versionName;
        } catch (Exception e) {
            return "V0.0";
        }
    }

    private static HttpURLConnection openConnection(String url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(20000);
        connection.setReadTimeout(45000);
        connection.setInstanceFollowRedirects(true);
        connection.setRequestProperty("User-Agent", "Kommunalka-Android");
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        if (connection instanceof HttpsURLConnection) {
            try {
                SSLContext context = SSLContext.getInstance("TLSv1.2");
                context.init(null, null, new SecureRandom());
                ((HttpsURLConnection) connection).setSSLSocketFactory(context.getSocketFactory());
            } catch (Exception ignored) {
            }
        }
        return connection;
    }

    private static String readUrl(String url) throws IOException {
        HttpURLConnection connection = openConnection(url);
        try {
            int code = connection.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new IOException("HTTP " + code);
            }
            InputStream in = connection.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int len;
            while ((len = in.read(buffer)) > 0) out.write(buffer, 0, len);
            in.close();
            return new String(out.toByteArray(), "UTF-8");
        } finally {
            connection.disconnect();
        }
    }

    public static int compareVersions(String left, String right) {
        String a = left == null ? "" : left.trim();
        String b = right == null ? "" : right.trim();
        if (a.startsWith("V") || a.startsWith("v")) a = a.substring(1);
        if (b.startsWith("V") || b.startsWith("v")) b = b.substring(1);
        String[] pa = a.split("\\.");
        String[] pb = b.split("\\.");
        int count = Math.max(pa.length, pb.length);
        for (int i = 0; i < count; i++) {
            int va = 0;
            int vb = 0;
            try {
                if (i < pa.length) va = Integer.parseInt(pa[i].replaceAll("[^0-9]", ""));
                if (i < pb.length) vb = Integer.parseInt(pb[i].replaceAll("[^0-9]", ""));
            } catch (Exception ignored) {
            }
            if (va < vb) return -1;
            if (va > vb) return 1;
        }
        return 0;
    }

    public static Result findLatest() {
        Result result = new Result();
        String bestVersion = "";
        String bestUrl = "";
        String bestName = "";
        try {
            String json = readUrl(API_CONTENTS);
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) continue;
                String name = item.optString("name", "");
                if (!name.matches("(?i)^V\\d+(\\.\\d+)*\\.apk$")) continue;
                String version = name.substring(0, name.length() - 4);
                String url = item.optString("download_url", RAW_BASE + name);
                if (bestVersion.length() == 0 || compareVersions(version, bestVersion) > 0) {
                    bestVersion = version;
                    bestUrl = url;
                    bestName = name;
                }
            }
        } catch (Exception ignored) {
        }
        if (bestVersion.length() == 0) {
            try {
                String file = readUrl(RAW_BASE + "latest.txt").trim();
                if (file.matches("(?i)^V\\d+(\\.\\d+)*\\.apk$")) {
                    bestName = file;
                    bestVersion = file.substring(0, file.length() - 4);
                    bestUrl = RAW_BASE + file;
                }
            } catch (Exception e) {
                result.ok = false;
                result.message = "Не удалось связаться с GitHub: " + e.getMessage();
                return result;
            }
        }
        if (bestVersion.length() == 0) {
            result.ok = false;
            result.message = "В папке apk/ репозитория пока нет файлов вида V0.18.apk";
            return result;
        }
        result.ok = true;
        result.version = bestVersion;
        result.fileName = bestName;
        result.url = bestUrl;
        result.message = "Последняя версия на GitHub: " + bestVersion;
        return result;
    }

    /** Проверяет, подписан ли APK тем же ключом, что и установленное приложение. */
    public static boolean isSameSignature(Context context, File apk) {
        try {
            PackageManager pm = context.getPackageManager();
            PackageInfo installed = pm.getPackageInfo(context.getPackageName(), PackageManager.GET_SIGNATURES);
            PackageInfo archive = pm.getPackageArchiveInfo(apk.getAbsolutePath(), PackageManager.GET_SIGNATURES);
            if (installed == null || archive == null) return false;
            Signature[] a = installed.signatures;
            Signature[] b = archive.signatures;
            if (a == null || b == null || a.length == 0 || b.length == 0 || a.length != b.length) return false;
            for (Signature sa : a) {
                boolean found = false;
                for (Signature sb : b) {
                    if (sa.equals(sb)) {
                        found = true;
                        break;
                    }
                }
                if (!found) return false;
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static File download(Context context, String url, String fileName) throws IOException {
        String safeName = fileName == null ? "update.apk" : fileName.replaceAll("[^0-9A-Za-z_.-]", "_");
        if (!safeName.toLowerCase(Locale.US).endsWith(".apk")) safeName = safeName + ".apk";
        File dir = new File(context.getFilesDir(), "updates");
        if (!dir.exists()) dir.mkdirs();
        File target = new File(dir, safeName);
        HttpURLConnection connection = openConnection(url);
        try {
            int code = connection.getResponseCode();
            if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
            InputStream in = connection.getInputStream();
            FileOutputStream out = new FileOutputStream(target);
            try {
                byte[] buffer = new byte[16384];
                int len;
                while ((len = in.read(buffer)) > 0) out.write(buffer, 0, len);
                out.flush();
            } finally {
                out.close();
                in.close();
            }
        } finally {
            connection.disconnect();
        }
        if (target.length() < 1024) {
            target.delete();
            throw new IOException("Скачанный файл слишком мал и не похож на APK");
        }
        return target;
    }
}

