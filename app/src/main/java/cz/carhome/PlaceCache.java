package cz.carhome;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.location.Location;

/**
 * Every place the car has been looked up at, kept on disk so familiar routes need no network. Cells of
 * about 45 x 28 m; the oldest tenth goes when the table passes MAX rows (roughly 40 MB).
 */
final class PlaceCache extends SQLiteOpenHelper {
    private static final int MAX = 400_000;
    private static final double CELL = 0.0004;
    private static PlaceCache instance;

    private long rows = -1;

    private PlaceCache(Context c) { super(c.getApplicationContext(), "places.db", null, 1); }

    static synchronized PlaceCache get(Context c) {
        if (instance == null) instance = new PlaceCache(c);
        return instance;
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE p (id INTEGER PRIMARY KEY, cell TEXT UNIQUE NOT NULL, name TEXT NOT NULL, road TEXT)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int from, int to) { }

    private static String cell(Location fix) {
        return Math.round(fix.getLatitude() / CELL) + "," + Math.round(fix.getLongitude() / CELL);
    }

    /** {name, road} (road may be null) or null when this spot has not been seen. Background thread. */
    synchronized String[] find(Location fix) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT name, road FROM p WHERE cell = ?", new String[]{cell(fix)})) {
            return c.moveToFirst() ? new String[]{c.getString(0), c.getString(1)} : null;
        }
    }

    synchronized void put(Location fix, String name, String road) {
        SQLiteDatabase db = getWritableDatabase();
        if (rows < 0) rows = android.database.DatabaseUtils.queryNumEntries(db, "p");
        if (rows >= MAX) {
            db.execSQL("DELETE FROM p WHERE id IN (SELECT id FROM p ORDER BY id LIMIT ?)", new Object[]{MAX / 10});
            rows = android.database.DatabaseUtils.queryNumEntries(db, "p");
        }
        ContentValues v = new ContentValues();
        v.put("cell", cell(fix));
        v.put("name", name);
        v.put("road", road);
        if (db.insertWithOnConflict("p", null, v, SQLiteDatabase.CONFLICT_REPLACE) >= 0) rows++;
    }
}
