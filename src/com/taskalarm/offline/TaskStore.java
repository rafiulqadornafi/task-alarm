package com.taskalarm.offline;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;

/**
 * On-device database (SQLite) for tasks: name, date/start/end times,
 * enabled/done state. Fully offline, persists across restarts/reboot.
 * No account, no internet, no Firebase needed.
 */
public class TaskStore {
    public static class Task {
        public long id;
        public String name;
        public long startMillis;
        public long endMillis;
        public boolean enabled = true;
        public boolean done = false;
        public Task() {}
        public Task(long id, String name, long start, long end) {
            this.id = id; this.name = name; this.startMillis = start; this.endMillis = end;
        }
    }

    private static final String PREFS = "task_alarm";
    public static final String KEY_SONG_URI = "song_uri";
    public static final String KEY_SONG_NAME = "song_name";

    private static class Db extends SQLiteOpenHelper {
        Db(Context c) { super(c, "task_alarm.db", null, 2); }
        @Override public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE tasks (" +
                    "id INTEGER PRIMARY KEY, " +
                    "name TEXT NOT NULL, " +
                    "start_millis INTEGER NOT NULL, " +
                    "end_millis INTEGER NOT NULL, " +
                    "start_date_millis INTEGER, " +
                    "end_date_millis INTEGER, " +
                    "enabled INTEGER NOT NULL DEFAULT 1, " +
                    "done INTEGER NOT NULL DEFAULT 0, " +
                    "created_millis INTEGER NOT NULL DEFAULT 0)");
        }
        /**
         * v1 -> v2: separate start/end dates. start_millis/end_millis already
         * hold absolute date+time values, so existing tasks keep working;
         * we only ADD explicit date columns and backfill them. Nothing is
         * dropped or wiped, so saved tasks are preserved on update.
         */
        @Override public void onUpgrade(SQLiteDatabase db, int oldV, int newV) {
            if (oldV < 2) {
                if (!hasColumn(db, "start_date_millis"))
                    db.execSQL("ALTER TABLE tasks ADD COLUMN start_date_millis INTEGER");
                if (!hasColumn(db, "end_date_millis"))
                    db.execSQL("ALTER TABLE tasks ADD COLUMN end_date_millis INTEGER");
                db.execSQL("UPDATE tasks SET start_date_millis = start_millis " +
                        "WHERE start_date_millis IS NULL");
                db.execSQL("UPDATE tasks SET end_date_millis = end_millis " +
                        "WHERE end_date_millis IS NULL");
            }
        }
        private boolean hasColumn(SQLiteDatabase db, String column) {
            Cursor cur = db.rawQuery("PRAGMA table_info(tasks)", null);
            try {
                int idx = cur.getColumnIndex("name");
                while (cur.moveToNext()) {
                    if (column.equals(cur.getString(idx))) return true;
                }
            } finally { cur.close(); }
            return false;
        }
    }

    private static Db helper;
    private static synchronized SQLiteDatabase db(Context c) {
        if (helper == null) {
            helper = new Db(c.getApplicationContext());
            migrateFromPrefs(c.getApplicationContext(), helper.getWritableDatabase());
        }
        return helper.getWritableDatabase();
    }

    /** One-time migration from the earlier SharedPreferences JSON storage. */
    private static void migrateFromPrefs(Context c, SQLiteDatabase db) {
        try {
            SharedPreferences p = prefs(c);
            String s = p.getString("tasks_json", null);
            if (s == null) return;
            Cursor cur = db.rawQuery("SELECT COUNT(*) FROM tasks", null);
            long count = 0;
            if (cur.moveToFirst()) count = cur.getLong(0);
            cur.close();
            if (count == 0) {
                JSONArray arr = new JSONArray(s);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    ContentValues v = new ContentValues();
                    v.put("id", o.getLong("id"));
                    v.put("name", o.optString("name", "Task"));
                    v.put("start_millis", o.getLong("start"));
                    v.put("end_millis", o.getLong("end"));
                    v.put("start_date_millis", o.getLong("start"));
                    v.put("end_date_millis", o.getLong("end"));
                    v.put("enabled", o.optBoolean("enabled", true) ? 1 : 0);
                    v.put("done", o.optBoolean("done", false) ? 1 : 0);
                    v.put("created_millis", System.currentTimeMillis());
                    db.insertWithOnConflict("tasks", null, v, SQLiteDatabase.CONFLICT_REPLACE);
                }
            }
            p.edit().remove("tasks_json").apply();
        } catch (Exception ignored) {}
    }

    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static Task fromCursor(Cursor cur) {
        Task t = new Task();
        t.id = cur.getLong(cur.getColumnIndexOrThrow("id"));
        t.name = cur.getString(cur.getColumnIndexOrThrow("name"));
        t.startMillis = cur.getLong(cur.getColumnIndexOrThrow("start_millis"));
        t.endMillis = cur.getLong(cur.getColumnIndexOrThrow("end_millis"));
        t.enabled = cur.getInt(cur.getColumnIndexOrThrow("enabled")) != 0;
        t.done = cur.getInt(cur.getColumnIndexOrThrow("done")) != 0;
        return t;
    }

    private static ContentValues values(Task t) {
        ContentValues v = new ContentValues();
        v.put("id", t.id);
        v.put("name", t.name);
        v.put("start_millis", t.startMillis);
        v.put("end_millis", t.endMillis);
        v.put("start_date_millis", t.startMillis);
        v.put("end_date_millis", t.endMillis);
        v.put("enabled", t.enabled ? 1 : 0);
        v.put("done", t.done ? 1 : 0);
        v.put("created_millis", System.currentTimeMillis());
        return v;
    }

    public static synchronized List<Task> load(Context c) {
        List<Task> out = new ArrayList<>();
        try (Cursor cur = db(c).query("tasks", null, null, null, null, null, "end_millis ASC")) {
            while (cur.moveToNext()) out.add(fromCursor(cur));
        } catch (Exception ignored) {}
        return out;
    }

    public static synchronized void save(Context c, List<Task> tasks) {
        SQLiteDatabase d = db(c);
        d.beginTransaction();
        try {
            d.delete("tasks", null, null);
            for (Task t : tasks) d.insertWithOnConflict("tasks", null, values(t),
                    SQLiteDatabase.CONFLICT_REPLACE);
            d.setTransactionSuccessful();
        } finally { d.endTransaction(); }
    }

    public static synchronized Task find(Context c, long id) {
        try (Cursor cur = db(c).query("tasks", null, "id=?",
                new String[]{String.valueOf(id)}, null, null, null)) {
            if (cur.moveToFirst()) return fromCursor(cur);
        } catch (Exception ignored) {}
        return null;
    }

    /** Create or update (edit) a task in the database. */
    public static synchronized void update(Context c, Task task) {
        db(c).insertWithOnConflict("tasks", null, values(task), SQLiteDatabase.CONFLICT_REPLACE);
    }

    public static synchronized void delete(Context c, long id) {
        db(c).delete("tasks", "id=?", new String[]{String.valueOf(id)});
    }
}
