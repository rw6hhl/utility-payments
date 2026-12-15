package com.rw6hhl.kommunalka;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Резервная копия данных в общую папку «Загрузки/Kommunalka».
 * Копия остаётся на устройстве после удаления приложения, чтобы перенести данные в новую версию.
 */
public final class BackupHelper {
    public static final String BACKUP_FILE = "kommunalka-backup.json";
    public static final String FOLDER = "Kommunalka";
    private static final String DOWNLOADS_URI = "content://media/external/downloads";

    private BackupHelper() {
    }

    public static boolean needsStoragePermission(Context context) {
        if (Build.VERSION.SDK_INT >= 29) return false;
        if (Build.VERSION.SDK_INT >= 23) {
            return context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
                    || context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED;
        }
        return false;
    }

    private static void saveFile(Context context, String name, String mime, byte[] data) throws Exception {
        if (needsStoragePermission(context)) {
            throw new IOException("Нет разрешения на запись в папку «Загрузки»");
        }
        if (Build.VERSION.SDK_INT >= 29) {
            saveFileQ(context, name, mime, data);
            return;
        }
        File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), FOLDER);
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("Не удалось создать папку " + dir.getAbsolutePath());
        }
        File file = new File(dir, name);
        FileOutputStream out = new FileOutputStream(file);
        try {
            out.write(data);
        } finally {
            out.close();
        }
    }

    private static void saveFileQ(Context context, String name, String mime, byte[] data) throws Exception {
        ContentResolver resolver = context.getContentResolver();
        Uri collection = Uri.parse(DOWNLOADS_URI);
        deleteExistingQ(resolver, collection, name);
        ContentValues values = new ContentValues();
        values.put("_display_name", name);
        values.put("mime_type", mime);
        values.put("relative_path", Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER + "/");
        Uri uri = resolver.insert(collection, values);
        if (uri == null) throw new IOException("Не удалось создать файл в папке «Загрузки»");
        OutputStream out = resolver.openOutputStream(uri);
        if (out == null) throw new IOException("Не удалось открыть файл для записи");
        try {
            out.write(data);
            out.flush();
        } finally {
            out.close();
        }
    }

    private static void deleteExistingQ(ContentResolver resolver, Uri collection, String name) {
        Cursor cursor = null;
        try {
            cursor = resolver.query(collection, new String[]{"_id"},
                    "_display_name=? AND relative_path LIKE ?",
                    new String[]{name, "%" + FOLDER + "%"}, null);
            if (cursor != null) {
                while (cursor.moveToNext()) {
                    long id = cursor.getLong(0);
                    try {
                        resolver.delete(ContentUris.withAppendedId(collection, id), null, null);
                    } catch (Exception ignored) {
                    }
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (cursor != null) cursor.close();
        }
    }

    private static byte[] readFile(Context context, String name) throws Exception {
        if (needsStoragePermission(context)) {
            throw new IOException("Нет разрешения на чтение папки «Загрузки»");
        }
        if (Build.VERSION.SDK_INT >= 29) {
            return readFileQ(context, name);
        }
        File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), FOLDER);
        File file = new File(dir, name);
        if (!file.exists()) return null;
        FileInputStream in = new FileInputStream(file);
        try {
            return readAll(in);
        } finally {
            in.close();
        }
    }

    private static byte[] readFileQ(Context context, String name) throws Exception {
        ContentResolver resolver = context.getContentResolver();
        Uri collection = Uri.parse(DOWNLOADS_URI);
        Cursor cursor = null;
        byte[] data = null;
        try {
            cursor = resolver.query(collection, new String[]{"_id"},
                    "_display_name=? AND relative_path LIKE ?",
                    new String[]{name, "%" + FOLDER + "%"}, null);
            if (cursor != null && cursor.moveToFirst()) {
                Uri uri = ContentUris.withAppendedId(collection, cursor.getLong(0));
                InputStream in = resolver.openInputStream(uri);
                if (in != null) {
                    try {
                        data = readAll(in);
                    } finally {
                        in.close();
                    }
                }
            }
        } finally {
            if (cursor != null) cursor.close();
        }
        if (data != null) return data;
        File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), FOLDER);
        File file = new File(dir, name);
        if (!file.exists()) return null;
        try {
            FileInputStream in = new FileInputStream(file);
            try {
                return readAll(in);
            } finally {
                in.close();
            }
        } catch (Exception e) {
            return null;
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int len;
        while ((len = in.read(buffer)) > 0) out.write(buffer, 0, len);
        return out.toByteArray();
    }

    /** Сохраняет резервную копию базы. Возвращает путь для показа пользователю. */
    public static String exportBackup(Context context, DatabaseHelper db) throws Exception {
        String json = db.exportDataJson();
        saveFile(context, BACKUP_FILE, "application/json", json.getBytes("UTF-8"));
        return "Загрузки/" + FOLDER + "/" + BACKUP_FILE;
    }

    /** Тихо сохраняет копию, если разрешение уже есть (или Android 10+). */
    public static void exportBackupQuietly(Context context, DatabaseHelper db) {
        try {
            if (!needsStoragePermission(context)) {
                exportBackup(context, db);
            }
        } catch (Exception ignored) {
        }
    }

    public static String readBackup(Context context) throws Exception {
        byte[] data = readFile(context, BACKUP_FILE);
        if (data == null) return null;
        return new String(data, "UTF-8");
    }

    /** Восстанавливает данные из копии, только если база пуста (первый запуск после переустановки). */
    public static boolean restoreIfEmpty(Context context, DatabaseHelper db) {
        try {
            if (db.countAccounts() > 0 && !db.isBlankDefaultAccount()) return false;
            String json = readBackup(context);
            if (json == null || json.trim().length() == 0) return false;
            db.importDataJson(json);
            return db.countAccounts() > 0;
        } catch (Exception e) {
            return false;
        }
    }

    /** Импорт старой базы SQLite (kommunalka-old.db) из «Загрузки/Kommunalka» при первом запуске. */
    public static boolean restoreLegacySqliteIfEmpty(Context context, DatabaseHelper db) {
        try {
            if (db.countAccounts() > 0 && !db.isBlankDefaultAccount()) return false;
            byte[] data = readFile(context, "kommunalka-old.db");
            if (data == null || data.length < 100) return false;
            File tmp = new File(context.getFilesDir(), "kommunalka-legacy-import.db");
            FileOutputStream out = new FileOutputStream(tmp);
            try {
                out.write(data);
            } finally {
                out.close();
            }
            boolean ok = db.importLegacySqlite(tmp);
            tmp.delete();
            return ok;
        } catch (Exception e) {
            return false;
        }
    }

    /** Импорт выбранного пользователем файла старой базы SQLite. */
    public static boolean importLegacyFromUri(Context context, DatabaseHelper db, Uri uri) {
        File tmp = null;
        try {
            InputStream in = context.getContentResolver().openInputStream(uri);
            if (in == null) return false;
            byte[] data;
            try {
                data = readAll(in);
            } finally {
                in.close();
            }
            if (data == null || data.length < 100) return false;
            tmp = new File(context.getFilesDir(), "kommunalka-legacy-import.db");
            FileOutputStream out = new FileOutputStream(tmp);
            try {
                out.write(data);
            } finally {
                out.close();
            }
            return db.importLegacySqlite(tmp);
        } catch (Exception e) {
            return false;
        } finally {
            if (tmp != null) tmp.delete();
        }
    }

    /** Копирует APK в «Загрузки/Kommunalka», чтобы он остался после удаления старого приложения. */
    public static String exportApk(Context context, File apk) throws Exception {
        FileInputStream in = new FileInputStream(apk);
        byte[] data;
        try {
            data = readAll(in);
        } finally {
            in.close();
        }
        saveFile(context, apk.getName(), "application/vnd.android.package-archive", data);
        return "Загрузки/" + FOLDER + "/" + apk.getName();
    }
}
