package com.app.attendencerecord.db;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.app.attendencerecord.model.Visitor;

import java.util.ArrayList;
import java.util.List;

public class VisitorDao {

    private static final String COLS =
            "id, name, phone, email, photo_path, qr_token, status, registered_by, created_at";

    private static final String SELECT =
            "SELECT v.id, v.name, v.phone, v.email, v.photo_path, v.qr_token, " +
                    "v.status, v.registered_by, v.created_at, v.visitor_type_id, t.name " +
                    "FROM visitors v LEFT JOIN visitor_types t ON t.id = v.visitor_type_id ";
    private final DbHelper helper;

    public VisitorDao(Context ctx) { helper = DbHelper.get(ctx); }

    public List<Visitor> search(String query, String status, Long typeId) {
        StringBuilder sql = new StringBuilder(SELECT + "WHERE 1=1");
        List<String> args = new ArrayList<>();

        if (query != null && !query.trim().isEmpty()) {
            String like = "%" + query.trim() + "%";
            sql.append(" AND (v.name LIKE ? OR v.phone LIKE ? OR v.email LIKE ? OR t.name LIKE ?)");
            args.add(like); args.add(like); args.add(like); args.add(like);
        }

        if (status != null) {
            sql.append(" AND v.status = ?");
            args.add(status);
        }

        if(typeId != null){
            sql.append(" AND v.visitor_type_id = ?");
            args.add(String.valueOf(typeId));
        }
        sql.append(" ORDER BY v.name COLLATE NOCASE");

        List<Visitor> list = new ArrayList<>();
        try (Cursor c = helper.getReadableDatabase().rawQuery(sql.toString(), args.toArray(new String[0]))) {
            while (c.moveToNext()) list.add(from(c));
        }
        return list;
    }
    public Visitor getById(long id) {
        try (Cursor c = helper.getReadableDatabase().rawQuery(
                SELECT + "WHERE v.id = ?", new String[]{String.valueOf(id)})) {
            return c.moveToFirst() ? from(c) : null;
        }
    }

    public Visitor getByToken(String token) {
        try (Cursor c = helper.getReadableDatabase().rawQuery(
                SELECT + "WHERE v.qr_token = ?", new String[]{token})) {
            return c.moveToFirst() ? from(c) : null;
        }
    }

    public long insert(Visitor v) {
        ContentValues cv = toValues(v);
        cv.put("qr_token", v.qrToken);
        cv.put("registered_by", v.registeredBy);
        return helper.getWritableDatabase().insertOrThrow("visitors", null, cv);
    }

    public void update(Visitor v) {
        helper.getWritableDatabase().update("visitors", toValues(v), "id = ?",
                new String[]{String.valueOf(v.id)});
    }

    public void setStatus(long id, String status) {
        ContentValues cv = new ContentValues();
        cv.put("status", status);
        helper.getWritableDatabase().update("visitors", cv, "id = ?", new String[]{String.valueOf(id)});
    }

    private ContentValues toValues(Visitor v) {
        ContentValues cv = new ContentValues();
        cv.put("name", v.name);
        cv.put("phone", v.phone);
        cv.put("email", v.email);
        cv.put("photo_path", v.photoPath);
        if (v.visitorTypeId != null) cv.put("visitor_type_id", v.visitorTypeId);
        else cv.putNull("visitor_type_id");
        return cv;
    }

    private Visitor from(Cursor c) {
        Visitor v = new Visitor();
        v.id = c.getLong(0);
        v.name = c.getString(1);
        v.phone = c.getString(2);
        v.email = c.getString(3);
        v.photoPath = c.getString(4);
        v.qrToken = c.getString(5);
        v.status = c.getString(6);
        v.registeredBy = c.getLong(7);
        v.createdAt = c.getString(8);
        v.visitorTypeId = c.isNull(9) ? null : c.getLong(9);
        v.visitorTypeName = c.getString(10);
        return v;
    }
}