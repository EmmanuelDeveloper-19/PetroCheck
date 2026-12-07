package com.app.attendencerecord.ui;

import android.content.Intent;
import android.database.Cursor;
import android.os.Bundle;
import android.widget.Button;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.app.attendencerecord.R;
import com.app.attendencerecord.db.DbHelper;
import com.app.attendencerecord.util.PasswordUtil;
import com.app.attendencerecord.util.SessionManager;
import com.google.android.material.textfield.TextInputEditText;

public class LoginActivity extends AppCompatActivity {

    private TextInputEditText etUser, etPass;
    private SessionManager session;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        session = new SessionManager(this);
        if (session.isLoggedIn()) { goHome(); return; }

        setContentView(R.layout.activty_login);
        etUser = findViewById(R.id.etUser);
        etPass = findViewById(R.id.etPass);
        ((Button) findViewById(R.id.btnLogin)).setOnClickListener(v -> attemptLogin());
    }

    private void attemptLogin() {
        String user = etUser.getText().toString().trim();
        String pass = etPass.getText().toString();
        if (user.isEmpty() || pass.isEmpty()) {
            Toast.makeText(this, "Completa los campos", Toast.LENGTH_SHORT).show();
            return;
        }

        try (Cursor c = DbHelper.get(this).getReadableDatabase().rawQuery(
                "SELECT id, name, password, role FROM users WHERE username = ? AND status = 'active'",
                new String[]{user})) {
            if (c.moveToFirst() && PasswordUtil.verify(pass, c.getString(2))) {
                session.login(c.getLong(0), c.getString(1), c.getString(3));
                goHome();
            } else {
                Toast.makeText(this, "Usuario o contraseña incorrectos", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void goHome(){
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }
}
