
package com.app.attendencerecord.ui;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.app.attendencerecord.R;
import com.app.attendencerecord.model.Visitor;

import java.util.ArrayList;
import java.util.List;

public class VisitorAdapter extends RecyclerView.Adapter<VisitorAdapter.VH> {

    public interface Listener {
        void onView(Visitor v);
        void onEdit(Visitor v);
        void onToggle(Visitor v);
    }

    private final List<Visitor> items = new ArrayList<>();
    private final Listener listener;

    public VisitorAdapter(Listener listener) {
        this.listener = listener;
    }

    public void setItems(List<Visitor> data) {
        items.clear();

        if (data != null) {
            items.addAll(data);
        }

        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {

        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_visitor, parent, false);

        return new VH(view);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {

        Visitor visitor = items.get(position);

        // Nombre completo
        holder.tvName.setText(visitor.name);

        // Tipo de visitante
        holder.tvType.setText(
                visitor.visitorTypeName != null
                        ? visitor.visitorTypeName
                        : "Sin tipo asignado"
        );

        // Estatus
        boolean active = visitor.isActive();

        holder.tvStatus.setText(active ? "Activo" : "Inactivo");

        holder.tvStatus.setTextColor(
                holder.itemView.getContext().getColor(
                        active ? R.color.primary : R.color.error
                )
        );

        holder.tvStatus.setBackgroundResource(
                active
                        ? R.drawable.bg_status_active
                        : R.drawable.bg_status_inactive
        );

        // No atenuar toda la tarjeta cuando está inactivo
        holder.itemView.setAlpha(1f);

        // Acciones
        holder.btnView.setOnClickListener(v ->
                listener.onView(visitor)
        );

        holder.btnEdit.setOnClickListener(v ->
                listener.onEdit(visitor)
        );

        holder.btnDelete.setOnClickListener(v ->
                listener.onToggle(visitor)
        );
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {

        TextView tvName;
        TextView tvType;
        TextView tvStatus;

        ImageButton btnView;
        ImageButton btnEdit;
        ImageButton btnDelete;

        VH(@NonNull View view) {
            super(view);

            tvName = view.findViewById(R.id.tvName);
            tvType = view.findViewById(R.id.tvType);
            tvStatus = view.findViewById(R.id.tvStatus);

            btnView = view.findViewById(R.id.btnView);
            btnEdit = view.findViewById(R.id.btnEdit);
            btnDelete = view.findViewById(R.id.btnDelete);
        }
    }
}
