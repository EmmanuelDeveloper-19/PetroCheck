package com.app.attendencerecord.util;

import android.content.Context;
import android.content.SharedPreferences;

public class SessionManager {
    private final SharedPreferences sp;

    public SessionManager(Context ctx) {
        sp = ctx.getSharedPreferences("session", Context.MODE_PRIVATE);
    }
    public void login(long id, String name, String role) {
        sp.edit().putLong("id", id).putString("name", name).putString("role", role).apply();
    }
    public void logout() { sp.edit().clear().apply(); }
    public boolean isLoggedIn() { return sp.getLong("id", -1) != -1; }
    public long getUserId() { return sp.getLong("id", -1); }
    public String getName() { return sp.getString("name", ""); }
    public boolean isAdmin() { return "admin".equals(sp.getString("role", "")); }
}
