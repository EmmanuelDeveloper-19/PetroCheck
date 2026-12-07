package com.app.attendencerecord.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.app.attendencerecord.R;
import com.app.attendencerecord.db.VisitorTypeDao;
import com.app.attendencerecord.model.VisitorType;

import java.util.List;

public class VisitorTypesFragment extends Fragment implements VisitorTypeAdapter.Listener {

    private VisitorTypeDao dao;
    private VisitorTypeAdapter adapter;
    private TextView tvEmpty;

    @Nullable @Override
    public View onCreateView(@NonNull LayoutInflater inf, @Nullable ViewGroup c, @Nullable Bundle b) {
        View v = inf.inflate(R.layout.fragment_visitor_types, c, false);
        dao = new VisitorTypeDao(requireContext());
        tvEmpty = v.findViewById(R.id.tvEmpty);

        adapter = new VisitorTypeAdapter(this);
        RecyclerView rv = v.findViewById(R.id.rv);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        rv.setAdapter(adapter);

        v.findViewById(R.id.fabAdd).setOnClickListener(x -> showNameDialog(null));
        return v;
    }

    @Override
    public void onResume() {
        super.onResume();
        reload();
    }

    private void reload() {
        List<VisitorType> list = dao.list();
        adapter.setItems(list);
        tvEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
    }

    /** type == null → crear; type != null → renombrar. */
    private void showNameDialog(@Nullable VisitorType type) {
        EditText et = new EditText(requireContext());
        et.setHint("Nombre del tipo");
        et.setSingleLine(true);
        et.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(50)});
        if (type != null) { et.setText(type.name); et.setSelection(type.name.length()); }
        int pad = (int) (20 * getResources().getDisplayMetrics().density);

        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setTitle(type == null ? "Nuevo tipo" : "Editar tipo")
                .setView(et, pad, pad / 2, pad, 0)
                .setPositiveButton("Guardar", null)   // se asigna abajo para no cerrar si hay error
                .setNegativeButton("Cancelar", null)
                .create();
        dialog.show();

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(x -> {
            String name = et.getText().toString().trim();
            if (name.isEmpty()) { et.setError("Escribe un nombre"); return; }

            boolean ok = type == null ? dao.insert(name) : dao.rename(type.id, name);
            if (!ok) { et.setError("Ya existe un tipo con ese nombre"); return; }

            dialog.dismiss();
            reload();
        });
    }

    @Override public void onEdit(VisitorType t) { showNameDialog(t); }

    @Override
    public void onDelete(VisitorType t) {
        if (t.visitorCount > 0) {
            new AlertDialog.Builder(requireContext())
                    .setTitle("No se puede eliminar")
                    .setMessage("\"" + t.name + "\" lo usan " + t.visitorCount
                            + " visitante(s). Cámbiales el tipo primero.")
                    .setPositiveButton("Entendido", null)
                    .show();
            return;
        }
        new AlertDialog.Builder(requireContext())
                .setTitle("Eliminar tipo")
                .setMessage("¿Eliminar \"" + t.name + "\"?")
                .setPositiveButton("Eliminar", (d, w) -> {
                    if (!dao.delete(t.id)) {
                        Toast.makeText(requireContext(), "No se pudo eliminar", Toast.LENGTH_SHORT).show();
                    }
                    reload();
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }
}