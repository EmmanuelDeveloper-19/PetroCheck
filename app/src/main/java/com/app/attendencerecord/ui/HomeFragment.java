package com.app.attendencerecord.ui;

import android.database.Cursor;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.app.attendencerecord.R;
import com.app.attendencerecord.db.DbHelper;

public class HomeFragment extends Fragment {

    private TextView tvActive, tvToday;

    @Nullable @Override
    public View onCreateView(@NonNull LayoutInflater inf, @Nullable ViewGroup c, @Nullable Bundle b) {
        View v = inf.inflate(R.layout.fragment_home, c, false);
        tvActive = v.findViewById(R.id.tvActive);
        tvToday = v.findViewById(R.id.tvToday);
        v.findViewById(R.id.btnLogout).setOnClickListener(x -> ((MainActivity) requireActivity()).logout());
        return v;
    }

    @Override
    public void onResume() {
        super.onResume();
        tvActive.setText(String.valueOf(count(
                "SELECT COUNT(*) FROM visitors WHERE status = 'active'")));
        tvToday.setText(String.valueOf(count(
                "SELECT COUNT(DISTINCT visitor_id) FROM attendances " +
                        "WHERE date(check_in) = date('now','localtime')")));
    }

    private int count(String sql) {
        try (Cursor c = DbHelper.get(requireContext()).getReadableDatabase().rawQuery(sql, null)) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        }
    }
}