package com.app.attendencerecord.db;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;

import com.app.attendencerecord.model.Visitor;
import com.app.attendencerecord.model.VisitorType;

import android.database.sqlite.SQLiteConstraintException;
import android.database.sqlite.SQLiteDatabase;


import java.util.ArrayList;
import java.util.List;

public class VisitorTypeDao {

    private final DbHelper helper;

    public VisitorTypeDao(Context ctx) { helper = DbHelper.get(ctx); }

    public List<VisitorType> list() {
        List<VisitorType> list = new ArrayList<>();
        try (Cursor c = helper.getReadableDatabase().rawQuery(
                "SELECT t.id, t.name, " +
                        "(SELECT COUNT(*) FROM visitors v WHERE v.visitor_type_id = t.id) " +
                        "FROM visitor_types t ORDER BY t.name COLLATE NOCASE", null)) {
            while (c.moveToNext()) {
                VisitorType t = new VisitorType();
                t.id = c.getLong(0);
                t.name = c.getString(1);
                t.visitorCount = c.getInt(2);
                list.add(t);
            }
        }
        return list;
    }

    /** false si ya existe un tipo con ese nombre. */
    public boolean insert(String name) {
        ContentValues cv = new ContentValues();
        cv.put("name", name);
        try {
            helper.getWritableDatabase().insertOrThrow("visitor_types", null, cv);
            return true;
        } catch (SQLiteConstraintException e) {
            return false;
        }
    }

    /** false si el nuevo nombre ya lo tiene otro tipo. */
    public boolean rename(long id, String name) {
        ContentValues cv = new ContentValues();
        cv.put("name", name);
        try {
            helper.getWritableDatabase().update("visitor_types", cv, "id = ?",
                    new String[]{String.valueOf(id)});
            return true;
        } catch (SQLiteConstraintException e) {
            return false;
        }
    }

    /** false si hay visitantes usando este tipo (no se elimina). */
    public boolean delete(long id) {
        try {
            return helper.getWritableDatabase().delete("visitor_types", "id = ?",
                    new String[]{String.valueOf(id)}) > 0;
        } catch (SQLiteConstraintException e) {
            return false;
        }
    }
}