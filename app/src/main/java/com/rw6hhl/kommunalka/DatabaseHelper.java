package com.rw6hhl.kommunalka;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** Локальная база данных Android-версии «Коммуналки». */
public class DatabaseHelper extends SQLiteOpenHelper {
    private static final String DB_NAME = "kommunalka.db";
    private static final int DB_VERSION = 3;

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
                "login TEXT," +
                "aggregator_phone TEXT DEFAULT ''," +
                "dispatcher_phone TEXT DEFAULT ''," +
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
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE services ADD COLUMN aggregator_phone TEXT DEFAULT ''");
            db.execSQL("ALTER TABLE services ADD COLUMN dispatcher_phone TEXT DEFAULT ''");
            // V0.7: удаляем все ранее введённые личные данные, счета и показания.
            db.execSQL("DELETE FROM readings");
            db.execSQL("DELETE FROM services");
            db.execSQL("DELETE FROM accounts");
        }
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE services ADD COLUMN login TEXT");
        }
    }

    public static String defaultCompany(String key) {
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

    /** Создаёт пустой лицевой счёт без личных данных, если счетов ещё нет. */
    public long ensureDefaultAccount() {
        List<Account> existing = getAccounts();
        if (!existing.isEmpty()) return existing.get(0).id;
        Account a = new Account();
        a.title = "Основной счёт";
        a.fullName = "";
        a.address = "";
        a.city = "";
        a.email = "";
        a.active = true;
        return insertAccount(a);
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
                s.enabled = true;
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
        s.aggregatorPhone = safe(c.getString(c.getColumnIndexOrThrow("aggregator_phone")));
        s.dispatcherPhone = safe(c.getString(c.getColumnIndexOrThrow("dispatcher_phone")));
        s.login = safe(c.getString(c.getColumnIndexOrThrow("login")));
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
        v.put("login", safe(s.login));
        v.put("aggregator_phone", safe(s.aggregatorPhone));
        v.put("dispatcher_phone", safe(s.dispatcherPhone));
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

    /** Экспорт всей базы в JSON для резервной копии. */
    public String exportDataJson() throws Exception {
        JSONObject root = new JSONObject();
        root.put("app", "kommunalka");
        root.put("schema", DB_VERSION);
        root.put("accounts", tableToJson("accounts"));
        root.put("services", tableToJson("services"));
        root.put("readings", tableToJson("readings"));
        return root.toString();
    }

    private JSONArray tableToJson(String table) throws Exception {
        JSONArray array = new JSONArray();
        Cursor c = getReadableDatabase().rawQuery("SELECT * FROM " + table + " ORDER BY id ASC", null);
        try {
            while (c.moveToNext()) {
                JSONObject object = new JSONObject();
                for (int i = 0; i < c.getColumnCount(); i++) {
                    String name = c.getColumnName(i);
                    int type = c.getType(i);
                    if (type == Cursor.FIELD_TYPE_INTEGER) {
                        object.put(name, c.getLong(i));
                    } else if (type == Cursor.FIELD_TYPE_FLOAT) {
                        object.put(name, c.getDouble(i));
                    } else if (type == Cursor.FIELD_TYPE_NULL) {
                        object.put(name, JSONObject.NULL);
                    } else {
                        object.put(name, c.getString(i));
                    }
                }
                array.put(object);
            }
        } finally {
            c.close();
        }
        return array;
    }

    /** Импорт всей базы из JSON резервной копии. Текущие данные заменяются. */
    public void importDataJson(String json) throws Exception {
        JSONObject root = new JSONObject(json);
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.execSQL("DELETE FROM readings");
            db.execSQL("DELETE FROM services");
            db.execSQL("DELETE FROM accounts");
            insertJsonArray(db, "accounts", root.optJSONArray("accounts"));
            insertJsonArray(db, "services", root.optJSONArray("services"));
            insertJsonArray(db, "readings", root.optJSONArray("readings"));
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private void insertJsonArray(SQLiteDatabase db, String table, JSONArray array) throws Exception {
        if (array == null) return;
        for (int i = 0; i < array.length(); i++) {
            JSONObject object = array.getJSONObject(i);
            ContentValues values = new ContentValues();
            Iterator<String> keys = object.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                Object value = object.get(key);
                if (value == null || value == JSONObject.NULL) {
                    values.putNull(key);
                } else if (value instanceof Integer || value instanceof Long) {
                    values.put(key, ((Number) value).longValue());
                } else if (value instanceof Double || value instanceof Float) {
                    values.put(key, ((Number) value).doubleValue());
                } else {
                    values.put(key, value.toString());
                }
            }
            db.insertWithOnConflict(table, null, values, SQLiteDatabase.CONFLICT_REPLACE);
        }
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
