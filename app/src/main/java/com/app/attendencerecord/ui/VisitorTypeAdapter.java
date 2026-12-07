package com.app.attendencerecord.ui;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.app.attendencerecord.R;
import com.app.attendencerecord.model.VisitorType;

import java.util.ArrayList;
import java.util.List;

public class VisitorTypeAdapter extends RecyclerView.Adapter<VisitorTypeAdapter.VH> {

    public interface Listener {
        void onEdit(VisitorType t);
        void onDelete(VisitorType t);
    }

    private final List<VisitorType> items = new ArrayList<>();
    private final Listener listener;

    public VisitorTypeAdapter(Listener l) { listener = l; }

    public void setItems(List<VisitorType> data) {
        items.clear();
        items.addAll(data);
        notifyDataSetChanged();
    }

    @NonNull @Override
    public VH onCreateViewHolder(@NonNull ViewGroup p, int t) {
        return new VH(LayoutInflater.from(p.getContext()).inflate(R.layout.item_visitor_type, p, false));
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int pos) {
        VisitorType t = items.get(pos);
        h.tvName.setText(t.name);
        h.tvCount.setText(t.visitorCount == 1 ? "1 visitante" : t.visitorCount + " visitantes");
        h.btnEdit.setOnClickListener(x -> listener.onEdit(t));
        h.btnDelete.setOnClickListener(x -> listener.onDelete(t));
    }

    @Override public int getItemCount() { return items.size(); }

    static class VH extends RecyclerView.ViewHolder {
        TextView tvName, tvCount;
        Button btnEdit, btnDelete;
        VH(View v) {
            super(v);
            tvName = v.findViewById(R.id.tvName);
            tvCount = v.findViewById(R.id.tvCount);
            btnEdit = v.findViewById(R.id.btnEdit);
            btnDelete = v.findViewById(R.id.btnDelete);
        }
    }
}