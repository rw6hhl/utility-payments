package com.rw6hhl.kommunalka;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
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
            if ("update".equals(first) || "updates".equals(first)) {
                return "application/vnd.android.package-archive";
            }
        }
        return "application/pdf";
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
        File file = resolveFile(uri);
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        String name = uri.getLastPathSegment();
        MatrixCursor cursor = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        try {
            File file = resolveFile(uri);
            cursor.addRow(new Object[]{file.getName(), file.length()});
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
