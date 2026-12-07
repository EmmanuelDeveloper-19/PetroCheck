package com.app.attendencerecord.ui;


import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.app.attendencerecord.R;
import com.app.attendencerecord.model.Attendance;

import java.util.ArrayList;
import java.util.List;

public class AttendanceAdapter extends RecyclerView.Adapter<AttendanceAdapter.VH> {

    public interface Listener { void onCheckout(Attendance a); }

    private final List<Attendance> items = new ArrayList<>();
    private final Listener listener;
    private boolean isToday = true;

    public AttendanceAdapter(Listener l) { listener = l; }

    public void setItems(List<Attendance> data, boolean isToday) {
        this.isToday = isToday;
        items.clear();
        items.addAll(data);
        notifyDataSetChanged();
    }

    @NonNull @Override
    public VH onCreateViewHolder(@NonNull ViewGroup p, int t) {
        return new VH(LayoutInflater.from(p.getContext()).inflate(R.layout.item_attendance, p, false));
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int pos) {
        Attendance a = items.get(pos);
        h.tvVisitor.setText(a.visitorName);
        h.tvIn.setText(a.checkInTime);

        // Encargado: quien registró la entrada; si la salida la registró otro, también se muestra
        String user = a.registeredBy;
        if (a.checkoutBy != null && !a.checkoutBy.equals(a.registeredBy)) {
            user += "\n↳ " + a.checkoutBy;
        }
        h.tvUser.setText(user);

        h.tvOut.setOnClickListener(null);
        if (a.checkOutTime != null) {
            h.tvOut.setText(a.checkOutTime);
            h.tvOut.setTextColor(h.tvIn.getCurrentTextColor());
        } else if (isToday) {
            h.tvOut.setText("Marcar");
            h.tvOut.setTextColor(h.itemView.getContext().getColor(android.R.color.holo_blue_dark));
            h.tvOut.setOnClickListener(v -> listener.onCheckout(a));
        } else {
            h.tvOut.setText("Sin salida");
            h.tvOut.setTextColor(h.tvIn.getCurrentTextColor());
        }
    }

    @Override public int getItemCount() { return items.size(); }

    static class VH extends RecyclerView.ViewHolder {
        TextView tvVisitor, tvUser, tvIn, tvOut;
        VH(View v) {
            super(v);
            tvVisitor = v.findViewById(R.id.tvVisitor);
            tvUser = v.findViewById(R.id.tvUser);
            tvIn = v.findViewById(R.id.tvIn);
            tvOut = v.findViewById(R.id.tvOut);
        }
    }
}