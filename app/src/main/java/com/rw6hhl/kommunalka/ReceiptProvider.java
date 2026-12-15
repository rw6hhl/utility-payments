package com.rw6hhl.kommunalka;

import android.content.ContentProvider;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/** Раздача PDF-квитанций другим приложениям (печать, просмотр, отправка). */
public class ReceiptProvider extends ContentProvider {
    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public String getType(Uri uri) {
        java.util.List<String> segments = uri.getPathSegments();
        if (segments != null && segments.size() >= 2) {
            String first = segments.get(0);
            if ("update".equals(first) || "updates".equals(first) || "apk".equals(first)) {
                return "application/vnd.android.package-archive";
            }
        }
        return "application/pdf";
    }

    private static String lastSegment(Uri uri) throws FileNotFoundException {
        String name = uri.getLastPathSegment();
        if (name == null || name.contains("/") || name.contains("\\") || name.contains("..")) {
            throw new FileNotFoundException("Некорректное имя файла");
        }
        return name;
    }

    private ParcelFileDescriptor openPublicApk(String name) throws FileNotFoundException {
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                ContentResolver resolver = getContext().getContentResolver();
                Uri collection = Uri.parse("content://media/external/downloads");
                Cursor cursor = resolver.query(collection, new String[]{"_id"},
                        "_display_name=? AND relative_path LIKE ?",
                        new String[]{name, "%Kommunalka%"}, null);
                if (cursor != null) {
                    try {
                        if (cursor.moveToFirst()) {
                            Uri media = ContentUris.withAppendedId(collection, cursor.getLong(0));
                            return resolver.openFileDescriptor(media, "r");
                        }
                    } finally {
                        cursor.close();
                    }
                }
            } catch (Exception ignored) {
            }
        }
        File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), BackupHelper.FOLDER);
        File file = new File(dir, name);
        if (!file.exists()) throw new FileNotFoundException("Файл не найден в «Загрузки/Kommunalka»: " + name);
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    private File resolveFile(Uri uri) throws FileNotFoundException {
        String name = uri.getLastPathSegment();
        if (name == null || name.contains("/") || name.contains("\\") || name.contains("..")) {
            throw new FileNotFoundException("Некорректное имя файла");
        }
        String folder = "receipts";
        java.util.List<String> segments = uri.getPathSegments();
        if (segments != null && segments.size() >= 2) {
            String first = segments.get(0);
            if ("update".equals(first) || "updates".equals(first)) folder = "updates";
        }
        File file = new File(new File(getContext().getFilesDir(), folder), name);
        if (!file.exists()) throw new FileNotFoundException(file.getAbsolutePath());
        return file;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        java.util.List<String> segments = uri.getPathSegments();
        if (segments != null && segments.size() >= 2 && "apk".equals(segments.get(0))) {
            return openPublicApk(lastSegment(uri));
        }
        File file = resolveFile(uri);
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        String name = uri.getLastPathSegment();
        MatrixCursor cursor = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        java.util.List<String> segments = uri.getPathSegments();
        try {
            if (segments != null && segments.size() >= 2 && "apk".equals(segments.get(0))) {
                name = lastSegment(uri);
                cursor.addRow(new Object[]{name, 0});
            } else {
                File file = resolveFile(uri);
                cursor.addRow(new Object[]{file.getName(), file.length()});
            }
        } catch (Exception ignored) {
            if (name != null) {
                // файла ещё нет — курсор остаётся пустым
            }
        }
        return cursor;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
