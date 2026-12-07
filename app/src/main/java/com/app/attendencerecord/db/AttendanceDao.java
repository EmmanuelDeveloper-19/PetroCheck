package com.app.attendencerecord.db;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.app.attendencerecord.model.Attendance;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class AttendanceDao {

    public static class Result {
        public final boolean isCheckIn;
        public final String time;
        Result(boolean isCheckIn, String time) { this.isCheckIn = isCheckIn; this.time = time; }
    }

    private static final String TODAY = "date('now','localtime')";
    private final DbHelper helper;

    public AttendanceDao(Context ctx) { helper = DbHelper.get(ctx); }

    /** Asistencias de un día (yyyy-MM-dd), con filtro opcional por nombre del visitante. */
    public List<Attendance> listByDate(String date, String visitorQuery) {
        StringBuilder sql = new StringBuilder(
                "SELECT a.id, a.visitor_id, v.name, v.photo_path, u.name, cu.name, " +
                        "strftime('%H:%M', a.check_in), strftime('%H:%M', a.check_out) " +
                        "FROM attendances a " +
                        "JOIN visitors v ON v.id = a.visitor_id " +
                        "JOIN users u ON u.id = a.user_id " +
                        "LEFT JOIN users cu ON cu.id = a.checkout_user_id " +
                        "WHERE date(a.check_in) = ?");
        List<String> args = new ArrayList<>();
        args.add(date);

        if (visitorQuery != null && !visitorQuery.trim().isEmpty()) {
            sql.append(" AND v.name LIKE ?");
            args.add("%" + visitorQuery.trim() + "%");
        }
        sql.append(" ORDER BY a.check_in DESC");

        List<Attendance> list = new ArrayList<>();
        try (Cursor c = helper.getReadableDatabase().rawQuery(sql.toString(), args.toArray(new String[0]))) {
            while (c.moveToNext()) {
                Attendance a = new Attendance();
                a.id = c.getLong(0);
                a.visitorId = c.getLong(1);
                a.visitorName = c.getString(2);
                a.visitorPhoto = c.getString(3);
                a.registeredBy = c.getString(4);
                a.checkoutBy = c.getString(5);
                a.checkInTime = c.getString(6);
                a.checkOutTime = c.getString(7);
                list.add(a);
            }
        }
        return list;
    }

    /** Entrada si no tiene una abierta hoy; salida si la tiene. Todo en una transacción. */
    public Result toggle(long visitorId, long userId) {
        SQLiteDatabase db = helper.getWritableDatabase();
        String now = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date());
        db.beginTransaction();
        try {
            long openId = -1;
            try (Cursor c = db.rawQuery(
                    "SELECT id FROM attendances WHERE visitor_id = ? AND check_out IS NULL " +
                            "AND date(check_in) = " + TODAY + " ORDER BY check_in DESC LIMIT 1",
                    new String[]{String.valueOf(visitorId)})) {
                if (c.moveToFirst()) openId = c.getLong(0);
            }

            boolean isIn = openId == -1;
            if (isIn) {
                db.execSQL("INSERT INTO attendances (visitor_id, user_id, check_in) " +
                                "VALUES (?, ?, datetime('now','localtime'))",
                        new Object[]{visitorId, userId});
            } else {
                db.execSQL("UPDATE attendances SET check_out = datetime('now','localtime'), " +
                                "checkout_user_id = ? WHERE id = ?",
                        new Object[]{userId, openId});
            }
            db.setTransactionSuccessful();
            return new Result(isIn, now);
        } finally {
            db.endTransaction();
        }
    }

    /** Salida directa desde el botón de la tabla. */
    public void checkOut(long attendanceId, long userId) {
        helper.getWritableDatabase().execSQL(
                "UPDATE attendances SET check_out = datetime('now','localtime'), checkout_user_id = ? " +
                        "WHERE id = ? AND check_out IS NULL",
                new Object[]{userId, attendanceId});
    }

    /** Filas listas para exportar. from/to en formato yyyy-MM-dd (inclusive). */
    public boolean hasOpenToday(long visitorId) {
        return openIdToday(helper.getReadableDatabase(), visitorId) != -1;
    }

    /** Registra la ENTRADA con sus datos. Devuelve null si ya tenía una entrada abierta hoy. */
    public Result checkIn(long visitorId, long userId, String reason, String notes) {
        SQLiteDatabase db = helper.getWritableDatabase();
        db.beginTransaction();
        try {
            if (openIdToday(db, visitorId) != -1) return null;

            // El tipo se toma del visitante en este momento (visitor_type_id)
            db.execSQL("INSERT INTO attendances " +
                            "(visitor_id, user_id, visitor_type_id, reason, notes, check_in) " +
                            "VALUES (?, ?, (SELECT visitor_type_id FROM visitors WHERE id = ?), ?, ?, " +
                            "datetime('now','localtime'))",
                    new Object[]{visitorId, userId, visitorId, reason, notes});
            db.setTransactionSuccessful();
            return new Result(true, nowText());
        } finally {
            db.endTransaction();
        }
    }

    /** Registra la SALIDA de la entrada abierta de hoy. Devuelve null si no hay ninguna. */
    public Result checkOutVisitor(long visitorId, long userId) {
        SQLiteDatabase db = helper.getWritableDatabase();
        db.beginTransaction();
        try {
            long openId = openIdToday(db, visitorId);
            if (openId == -1) return null;

            db.execSQL("UPDATE attendances SET check_out = datetime('now','localtime'), " +
                            "checkout_user_id = ? WHERE id = ?",
                    new Object[]{userId, openId});
            db.setTransactionSuccessful();
            return new Result(false, nowText());
        } finally {
            db.endTransaction();
        }
    }

    private long openIdToday(SQLiteDatabase db, long visitorId) {
        try (Cursor c = db.rawQuery(
                "SELECT id FROM attendances WHERE visitor_id = ? AND check_out IS NULL " +
                        "AND date(check_in) = " + TODAY + " ORDER BY check_in DESC LIMIT 1",
                new String[]{String.valueOf(visitorId)})) {
            return c.moveToFirst() ? c.getLong(0) : -1;
        }
    }

    private String nowText() {
        return new SimpleDateFormat("hh:mm a", Locale.getDefault()).format(new Date());
    }
    public List<String[]> listForExport(String from, String to) {
        List<String[]> rows = new ArrayList<>();
        try (Cursor c = helper.getReadableDatabase().rawQuery(
                "SELECT date(a.check_in), v.name, IFNULL(v.phone,''), IFNULL(t.name,''), " +
                        "IFNULL(a.reason,''), strftime('%H:%M:%S', a.check_in), " +
                        "IFNULL(strftime('%H:%M:%S', a.check_out),''), " +
                        "IFNULL(CAST(ROUND((julianday(a.check_out) - julianday(a.check_in)) * 1440) AS INTEGER),''), " +
                        "u.name, IFNULL(a.notes,''), IFNULL(cu.name,'') " +
                        "FROM attendances a " +
                        "JOIN visitors v ON v.id = a.visitor_id " +
                        "LEFT JOIN visitor_types t ON t.id = a.visitor_type_id " +
                        "JOIN users u ON u.id = a.user_id " +
                        "LEFT JOIN users cu ON cu.id = a.checkout_user_id " +
                        "WHERE date(a.check_in) BETWEEN ? AND ? ORDER BY a.check_in",
                new String[]{from, to})) {
            while (c.moveToNext()) {
                String[] r = new String[11];
                for (int i = 0; i < 11; i++) r[i] = c.getString(i);
                rows.add(r);
            }
        }
        return rows;
    }
}
