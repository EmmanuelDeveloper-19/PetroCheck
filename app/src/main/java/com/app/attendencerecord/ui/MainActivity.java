package com.app.attendencerecord.ui;


import android.content.Intent;
import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.fragment.app.Fragment;

import com.app.attendencerecord.R;
import com.app.attendencerecord.util.SessionManager;
import com.google.android.material.bottomnavigation.BottomNavigationView;

public class MainActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle b) {
        AppCompatDelegate.setDefaultNightMode(
                AppCompatDelegate.MODE_NIGHT_NO
        );
        super.onCreate(b);
        setContentView(R.layout.activity_main);

        BottomNavigationView nav = findViewById(R.id.bottomNav);
        nav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            Fragment f;
            if (id == R.id.nav_home) f = new HomeFragment();
            else if (id == R.id.nav_visitors) f = new VisitorsFragment();
            else if (id == R.id.nav_attendances) f = new AttendancesFragment();
            else f = new VisitorTypesFragment();

            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.container, f).commit();
            return true;
        });

        if (b == null) nav.setSelectedItemId(R.id.nav_home);
    }

    public void logout() {
        new SessionManager(this).logout();
        startActivity(new Intent(this, LoginActivity.class));
        finishAffinity();
    }
}