package com.app.attendencerecord.db;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import com.app.attendencerecord.util.PasswordUtil;

public class DbHelper extends SQLiteOpenHelper {

    private static final String DB_NAME = "asistencias.db";
    private static final int DB_VERSION = 6;
    private static DbHelper instance;

    public static synchronized DbHelper get(Context ctx) {
        if (instance == null) instance = new DbHelper(ctx.getApplicationContext());
        return instance;
    }

    private DbHelper(Context ctx) {
        super(ctx, DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onConfigure(SQLiteDatabase db) {
        db.setForeignKeyConstraintsEnabled(true);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE users (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "name TEXT NOT NULL," +
                "username TEXT NOT NULL UNIQUE COLLATE NOCASE," +
                "password TEXT NOT NULL," +
                "role TEXT NOT NULL DEFAULT 'registrar' CHECK (role IN ('admin','registrar'))," +
                "status TEXT NOT NULL DEFAULT 'active' CHECK (status IN ('active','inactive'))," +
                "created_at TEXT NOT NULL DEFAULT (datetime('now','localtime'))," +
                "updated_at TEXT NOT NULL DEFAULT (datetime('now','localtime')))");

        db.execSQL("CREATE TABLE visitor_types (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "name TEXT NOT NULL UNIQUE COLLATE NOCASE)");

        db.execSQL("CREATE TABLE visitors (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "name TEXT NOT NULL," +
                "phone TEXT," +
                "email TEXT," +
                "photo_path TEXT," +
                "qr_token TEXT NOT NULL UNIQUE COLLATE NOCASE," +
                "status TEXT NOT NULL DEFAULT 'active' CHECK (status IN ('active','inactive'))," +
                "registered_by INTEGER," +
                "visitor_type_id INTEGER," +
                "created_at TEXT NOT NULL DEFAULT (datetime('now','localtime'))," +
                "updated_at TEXT NOT NULL DEFAULT (datetime('now','localtime'))," +
                "FOREIGN KEY (visitor_type_id) REFERENCES visitor_types(id)," +
                "FOREIGN KEY (registered_by) REFERENCES users(id))");

        db.execSQL("CREATE TABLE attendances (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "visitor_id INTEGER NOT NULL," +
                "user_id INTEGER NOT NULL," +
                "checkout_user_id INTEGER," +
                "visitor_type_id INTEGER," +
                "reason TEXT," +
                "notes TEXT," +
                "check_in TEXT NOT NULL," +
                "check_out TEXT," +
                "FOREIGN KEY (visitor_id) REFERENCES visitors(id)," +
                "FOREIGN KEY (user_id) REFERENCES users(id)," +
                "FOREIGN KEY (checkout_user_id) REFERENCES users(id)," +
                "FOREIGN KEY (visitor_type_id) REFERENCES visitor_types(id))");

        db.execSQL("CREATE INDEX idx_attendance_check_in ON attendances(check_in)");
        db.execSQL("CREATE INDEX idx_attendance_open ON attendances(visitor_id, check_out)");

        db.execSQL("CREATE TRIGGER trg_users_upd AFTER UPDATE ON users BEGIN " +
                "UPDATE users SET updated_at = datetime('now','localtime') WHERE id = NEW.id; END");
        db.execSQL("CREATE TRIGGER trg_visitors_upd AFTER UPDATE ON visitors BEGIN " +
                "UPDATE visitors SET updated_at = datetime('now','localtime') WHERE id = NEW.id; END");

        seedInitialData(db);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldV, int newV) {
        if (oldV < 2) {
            db.execSQL("CREATE TABLE IF NOT EXISTS visitor_types (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                    "name TEXT NOT NULL UNIQUE COLLATE NOCASE)");

            db.execSQL("INSERT OR IGNORE INTO visitor_types (name) VALUES " +
                    "('Contractor'), ('Resident'), ('Intern')");
        }

        if (oldV < 3) {
            db.execSQL("INSERT OR IGNORE INTO visitor_types (name) VALUES " +
                    "('Contratista'), ('Residente'), ('Practicante')");
        }

        if (oldV < 4) {
            db.execSQL("ALTER TABLE visitors ADD COLUMN visitor_type_id INTEGER");
        }

        if (oldV < 5) {
            // Reconstruir tablas con COLLATE NOCASE en columnas UNIQUE de forma segura
            db.execSQL("ALTER TABLE users RENAME TO users_old");
            db.execSQL("CREATE TABLE users (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                    "name TEXT NOT NULL," +
                    "username TEXT NOT NULL UNIQUE COLLATE NOCASE," +
                    "password TEXT NOT NULL," +
                    "role TEXT NOT NULL DEFAULT 'registrar' CHECK (role IN ('admin','registrar'))," +
                    "status TEXT NOT NULL DEFAULT 'active' CHECK (status IN ('active','inactive'))," +
                    "created_at TEXT NOT NULL DEFAULT (datetime('now','localtime'))," +
                    "updated_at TEXT NOT NULL DEFAULT (datetime('now','localtime')))");
            db.execSQL("INSERT OR IGNORE INTO users (id, name, username, password, role, status, created_at, updated_at) " +
                    "SELECT id, name, LOWER(TRIM(username)), password, role, status, created_at, updated_at FROM users_old");
            db.execSQL("DROP TABLE users_old");

            db.execSQL("ALTER TABLE visitor_types RENAME TO visitor_types_old");
            db.execSQL("CREATE TABLE visitor_types (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                    "name TEXT NOT NULL UNIQUE COLLATE NOCASE)");
            db.execSQL("INSERT OR IGNORE INTO visitor_types (id, name) " +
                    "SELECT id, TRIM(name) FROM visitor_types_old");
            db.execSQL("DROP TABLE visitor_types_old");

            db.execSQL("CREATE TRIGGER IF NOT EXISTS trg_users_upd AFTER UPDATE ON users BEGIN " +
                    "UPDATE users SET updated_at = datetime('now','localtime') WHERE id = NEW.id; END");

            seedInitialData(db);
        }
        if (oldV < 6) {
            db.execSQL("ALTER TABLE attendances ADD COLUMN visitor_type_id INTEGER " +
                    "REFERENCES visitor_types(id)");
            db.execSQL("ALTER TABLE attendances ADD COLUMN reason TEXT");
            db.execSQL("ALTER TABLE attendances ADD COLUMN notes TEXT");
            // Las asistencias anteriores toman el tipo actual de su visitante
            db.execSQL("UPDATE attendances SET visitor_type_id = " +
                    "(SELECT v.visitor_type_id FROM visitors v WHERE v.id = attendances.visitor_id)");
        }
    }

    private void seedInitialData(SQLiteDatabase db) {
        db.execSQL("INSERT OR IGNORE INTO visitor_types (name) VALUES " +
                "('Contratista'), ('Residente'), ('Practicante')");

        db.execSQL("INSERT OR IGNORE INTO users (name, username, password, role) VALUES (?,?,?,?)",
                new Object[]{"Administrador", "admin", PasswordUtil.hash("admin123"), "admin"});

        db.execSQL("INSERT OR IGNORE INTO users (name, username, password, role) VALUES (?,?,?,?)",
                new Object[]{"Vigilante", "vigilante", PasswordUtil.hash("PemexCaseta2026!"), "registrar"});
    }
}