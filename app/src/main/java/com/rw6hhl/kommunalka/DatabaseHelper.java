package com.rw6hhl.kommunalka;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

/** Локальная база данных Android-версии «Коммуналки». */
public class DatabaseHelper extends SQLiteOpenHelper {
    private static final String DB_NAME = "kommunalka.db";
    private static final int DB_VERSION = 1;

    public DatabaseHelper(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE accounts (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "title TEXT NOT NULL," +
                "full_name TEXT," +
                "address TEXT," +
                "city TEXT," +
                "email TEXT," +
                "active INTEGER DEFAULT 1)");
        db.execSQL("CREATE TABLE services (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "account_id INTEGER NOT NULL," +
                "service_key TEXT NOT NULL," +
                "company TEXT," +
                "account_number TEXT," +
                "unit TEXT," +
                "service_type TEXT DEFAULT 'meter'," +
                "tariff REAL DEFAULT 0," +
                "quantity REAL DEFAULT 0," +
                "enabled INTEGER DEFAULT 1," +
                "last_reading REAL DEFAULT 0," +
                "last_date TEXT," +
                "password_enc TEXT," +
                "UNIQUE(account_id, service_key))");
        db.execSQL("CREATE TABLE readings (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "account_id INTEGER NOT NULL," +
                "service_key TEXT NOT NULL," +
                "period TEXT NOT NULL," +
                "reading_date TEXT," +
                "value REAL NOT NULL," +
                "kind TEXT DEFAULT 'meter'," +
                "UNIQUE(account_id, service_key, period))");
        db.execSQL("CREATE INDEX idx_readings_account ON readings(account_id, service_key, period)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // Первая версия схемы; при развитии приложения здесь будет миграция.
    }

    public static String defaultCompany(String key) {
        if ("electricity".equals(key)) return "Ставрополькоммунэлектро";
        if ("water".equals(key)) return "Ставрополькрайводоканал";
        if ("gas".equals(key)) return "Газпром межрегионгаз Ставрополь";
        if ("tko".equals(key)) return "ООО «ЖКХ» (ТКО)";
        return "";
    }

    public static String defaultUnit(String key) {
        if ("electricity".equals(key)) return "кВт·ч";
        if ("water".equals(key)) return "м³";
        if ("gas".equals(key)) return "м³";
        if ("tko".equals(key)) return "чел.";
        return "";
    }

    public static String defaultType(String key) {
        return "tko".equals(key) ? "charge" : "meter";
    }

    public static String defaultAccountNumber(String key) {
        if ("electricity".equals(key)) return "24968/06";
        if ("water".equals(key)) return "160101000024968";
        if ("gas".equals(key)) return "3006024968";
        if ("tko".equals(key)) return "1519/19";
        return "";
    }

    public void seedIfEmpty() {
        if (countAccounts() > 0) return;
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues a = new ContentValues();
            a.put("title", "Основной счёт");
            a.put("full_name", "Иванов Иван Иванович");
            a.put("address", "п. Анджиевский, ул. Береговая, д. 1, кв. 4");
            a.put("city", "Минеральные Воды");
            a.put("email", "ivanov@example.ru");
            a.put("active", 1);
            long accountId = db.insert("accounts", null, a);
            if (accountId < 0) return;

            insertSeedService(db, accountId, "electricity", "24968/06", 0.0, 0.0, 0.0, "", "meter", 1);
            insertSeedService(db, accountId, "water", "160101000024968", 0.0, 0.0, 0.0, "", "meter", 1);
            insertSeedService(db, accountId, "gas", "3006024968", 0.0, 0.0, 13969.0, "2026-11-29", "meter", 1);
            insertSeedService(db, accountId, "tko", "1519/19", 224.94, 5.0, 0.0, "", "charge", 1);

            insertSeedReading(db, accountId, "electricity", "2026-07", "2026-07-02", 34582, "meter");
            insertSeedReading(db, accountId, "electricity", "2026-08", "2026-08-14", 35082, "meter");
            insertSeedReading(db, accountId, "electricity", "2026-09", "2026-09-10", 35382, "meter");
            insertSeedReading(db, accountId, "electricity", "2026-10", "2026-10-06", 35682, "meter");
            insertSeedReading(db, accountId, "electricity", "2026-11", "2026-11-03", 35982, "meter");
            insertSeedReading(db, accountId, "electricity", "2026-12", "2026-12-05", 36282, "meter");
            insertSeedReading(db, accountId, "water", "2026-12", "2026-12-05", 310, "meter");
            insertSeedReading(db, accountId, "gas", "2026-11", "2026-11-29", 13969, "meter");
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private void insertSeedService(SQLiteDatabase db, long accountId, String key, String accountNumber,
                                   double tariff, double quantity, double lastReading, String lastDate,
                                   String type, int enabled) {
        ContentValues v = new ContentValues();
        v.put("account_id", accountId);
        v.put("service_key", key);
        v.put("company", defaultCompany(key));
        v.put("account_number", accountNumber);
        v.put("unit", defaultUnit(key));
        v.put("service_type", type);
        v.put("tariff", tariff);
        v.put("quantity", quantity);
        v.put("enabled", enabled);
        v.put("last_reading", lastReading);
        v.put("last_date", lastDate);
        v.put("password_enc", "");
        db.insert("services", null, v);
    }

    private void insertSeedReading(SQLiteDatabase db, long accountId, String key, String period,
                                   String date, double value, String kind) {
        ContentValues v = new ContentValues();
        v.put("account_id", accountId);
        v.put("service_key", key);
        v.put("period", period);
        v.put("reading_date", date);
        v.put("value", value);
        v.put("kind", kind);
        db.insertWithOnConflict("readings", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public int countAccounts() {
        Cursor c = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM accounts", null);
        try {
            return c.moveToFirst() ? c.getInt(0) : 0;
        } finally {
            c.close();
        }
    }

    public List<Account> getAccounts() {
        List<Account> result = new ArrayList<Account>();
        Cursor c = getReadableDatabase().query("accounts", null, null, null, null, null, "id ASC");
        try {
            while (c.moveToNext()) {
                result.add(readAccount(c));
            }
        } finally {
            c.close();
        }
        return result;
    }

    public Account getAccount(long id) {
        Cursor c = getReadableDatabase().query("accounts", null, "id=?", new String[]{String.valueOf(id)}, null, null, null);
        try {
            return c.moveToFirst() ? readAccount(c) : null;
        } finally {
            c.close();
        }
    }

    private Account readAccount(Cursor c) {
        Account a = new Account();
        a.id = c.getLong(c.getColumnIndexOrThrow("id"));
        a.title = safe(c.getString(c.getColumnIndexOrThrow("title")));
        a.fullName = safe(c.getString(c.getColumnIndexOrThrow("full_name")));
        a.address = safe(c.getString(c.getColumnIndexOrThrow("address")));
        a.city = safe(c.getString(c.getColumnIndexOrThrow("city")));
        a.email = safe(c.getString(c.getColumnIndexOrThrow("email")));
        a.active = c.getInt(c.getColumnIndexOrThrow("active")) != 0;
        return a;
    }

    public long insertAccount(Account a) {
        ContentValues v = accountValues(a);
        long id = getWritableDatabase().insert("accounts", null, v);
        a.id = id;
        ensureServicesForAccount(id);
        return id;
    }

    public void updateAccount(Account a) {
        getWritableDatabase().update("accounts", accountValues(a), "id=?", new String[]{String.valueOf(a.id)});
    }

    private ContentValues accountValues(Account a) {
        ContentValues v = new ContentValues();
        v.put("title", safe(a.title));
        v.put("full_name", safe(a.fullName));
        v.put("address", safe(a.address));
        v.put("city", safe(a.city));
        v.put("email", safe(a.email));
        v.put("active", a.active ? 1 : 0);
        return v;
    }

    public void deleteAccount(long accountId) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete("readings", "account_id=?", new String[]{String.valueOf(accountId)});
            db.delete("services", "account_id=?", new String[]{String.valueOf(accountId)});
            db.delete("accounts", "id=?", new String[]{String.valueOf(accountId)});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public void ensureServicesForAccount(long accountId) {
        String[] keys = {"electricity", "water", "gas", "tko"};
        for (String key : keys) {
            if (getService(accountId, key) == null) {
                Service s = new Service();
                s.accountId = accountId;
                s.key = key;
                s.company = defaultCompany(key);
                s.accountNumber = "";
                s.unit = defaultUnit(key);
                s.serviceType = defaultType(key);
                s.enabled = false;
                insertService(s);
            }
        }
    }

    public List<Service> getServices(long accountId) {
        List<Service> result = new ArrayList<Service>();
        Cursor c = getReadableDatabase().query("services", null, "account_id=?", new String[]{String.valueOf(accountId)}, null, null, "id ASC");
        try {
            while (c.moveToNext()) result.add(readService(c));
        } finally {
            c.close();
        }
        return result;
    }

    public Service getService(long accountId, String key) {
        Cursor c = getReadableDatabase().query("services", null, "account_id=? AND service_key=?",
                new String[]{String.valueOf(accountId), key}, null, null, null);
        try {
            return c.moveToFirst() ? readService(c) : null;
        } finally {
            c.close();
        }
    }

    private Service readService(Cursor c) {
        Service s = new Service();
        s.id = c.getLong(c.getColumnIndexOrThrow("id"));
        s.accountId = c.getLong(c.getColumnIndexOrThrow("account_id"));
        s.key = safe(c.getString(c.getColumnIndexOrThrow("service_key")));
        s.company = safe(c.getString(c.getColumnIndexOrThrow("company")));
        s.accountNumber = safe(c.getString(c.getColumnIndexOrThrow("account_number")));
        s.unit = safe(c.getString(c.getColumnIndexOrThrow("unit")));
        s.serviceType = safe(c.getString(c.getColumnIndexOrThrow("service_type")));
        s.tariff = c.getDouble(c.getColumnIndexOrThrow("tariff"));
        s.quantity = c.getDouble(c.getColumnIndexOrThrow("quantity"));
        s.enabled = c.getInt(c.getColumnIndexOrThrow("enabled")) != 0;
        s.lastReading = c.getDouble(c.getColumnIndexOrThrow("last_reading"));
        s.lastDate = safe(c.getString(c.getColumnIndexOrThrow("last_date")));
        s.passwordEnc = safe(c.getString(c.getColumnIndexOrThrow("password_enc")));
        if (s.serviceType.length() == 0) s.serviceType = defaultType(s.key);
        return s;
    }

    public long insertService(Service s) {
        ContentValues v = serviceValues(s);
        return getWritableDatabase().insert("services", null, v);
    }

    public void updateService(Service s) {
        getWritableDatabase().update("services", serviceValues(s), "id=?", new String[]{String.valueOf(s.id)});
    }

    private ContentValues serviceValues(Service s) {
        ContentValues v = new ContentValues();
        v.put("account_id", s.accountId);
        v.put("service_key", s.key);
        v.put("company", safe(s.company));
        v.put("account_number", safe(s.accountNumber));
        v.put("unit", safe(s.unit));
        v.put("service_type", safe(s.serviceType));
        v.put("tariff", s.tariff);
        v.put("quantity", s.quantity);
        v.put("enabled", s.enabled ? 1 : 0);
        v.put("last_reading", s.lastReading);
        v.put("last_date", safe(s.lastDate));
        v.put("password_enc", safe(s.passwordEnc));
        return v;
    }

    public Reading getReading(long accountId, String serviceKey, String period) {
        Cursor c = getReadableDatabase().query("readings", null,
                "account_id=? AND service_key=? AND period=?",
                new String[]{String.valueOf(accountId), serviceKey, period}, null, null, null);
        try {
            return c.moveToFirst() ? readReading(c) : null;
        } finally {
            c.close();
        }
    }

    public List<Reading> getReadings(long accountId, String serviceKey) {
        List<Reading> result = new ArrayList<Reading>();
        Cursor c = getReadableDatabase().query("readings", null,
                "account_id=? AND service_key=?", new String[]{String.valueOf(accountId), serviceKey},
                null, null, "period ASC");
        try {
            while (c.moveToNext()) result.add(readReading(c));
        } finally {
            c.close();
        }
        return result;
    }

    public List<Reading> getReadingsForYear(long accountId, String year) {
        List<Reading> result = new ArrayList<Reading>();
        Cursor c = getReadableDatabase().query("readings", null,
                "account_id=? AND period LIKE ?", new String[]{String.valueOf(accountId), year + "-%"},
                null, null, "service_key ASC, period ASC");
        try {
            while (c.moveToNext()) result.add(readReading(c));
        } finally {
            c.close();
        }
        return result;
    }

    private Reading readReading(Cursor c) {
        Reading r = new Reading();
        r.id = c.getLong(c.getColumnIndexOrThrow("id"));
        r.accountId = c.getLong(c.getColumnIndexOrThrow("account_id"));
        r.serviceKey = safe(c.getString(c.getColumnIndexOrThrow("service_key")));
        r.period = safe(c.getString(c.getColumnIndexOrThrow("period")));
        r.readingDate = safe(c.getString(c.getColumnIndexOrThrow("reading_date")));
        r.value = c.getDouble(c.getColumnIndexOrThrow("value"));
        r.kind = safe(c.getString(c.getColumnIndexOrThrow("kind")));
        if (r.kind.length() == 0) r.kind = "meter";
        return r;
    }

    public void saveReading(long accountId, String serviceKey, String period, String date, double value, String kind) {
        ContentValues v = new ContentValues();
        v.put("account_id", accountId);
        v.put("service_key", serviceKey);
        v.put("period", period);
        v.put("reading_date", date);
        v.put("value", value);
        v.put("kind", kind);
        getWritableDatabase().insertWithOnConflict("readings", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    /** Предыдущее показание: последнее показание до периода, иначе базовое из настроек. */
    public double getPreviousReading(long accountId, String serviceKey, String period) {
        Cursor c = getReadableDatabase().query("readings", null,
                "account_id=? AND service_key=? AND period<? AND kind='meter'",
                new String[]{String.valueOf(accountId), serviceKey, period},
                null, null, "period DESC", "1");
        try {
            if (c.moveToFirst()) return c.getDouble(c.getColumnIndexOrThrow("value"));
        } finally {
            c.close();
        }
        Service s = getService(accountId, serviceKey);
        if (s != null && s.lastReading > 0) return s.lastReading;
        return Double.NaN;
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
