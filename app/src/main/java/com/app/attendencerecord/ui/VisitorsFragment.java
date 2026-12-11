package com.app.attendencerecord.ui;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.app.attendencerecord.R;
import com.app.attendencerecord.db.VisitorDao;
import com.app.attendencerecord.db.VisitorTypeDao;
import com.app.attendencerecord.model.Visitor;
import com.app.attendencerecord.model.VisitorType;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;

import java.util.ArrayList;
import java.util.List;

public class VisitorsFragment extends Fragment implements VisitorAdapter.Listener {

    private VisitorDao dao;
    private VisitorAdapter adapter;
    private TextInputEditText etSearch;
    private ChipGroup chipGroup;
    private TextView tvEmpty;
    private MaterialAutoCompleteTextView actTypeFilter;
    private List<VisitorType> types = new ArrayList<>();
    private Long filterTypeId = null;

    @Nullable @Override
    public View onCreateView(@NonNull LayoutInflater inf, @Nullable ViewGroup c, @Nullable Bundle b) {
        View v = inf.inflate(R.layout.fragment_visitors, c, false);
        dao = new VisitorDao(requireContext());

        etSearch = v.findViewById(R.id.etSearch);
        chipGroup = v.findViewById(R.id.chipGroup);
        tvEmpty = v.findViewById(R.id.tvEmpty);
        actTypeFilter = v.findViewById(R.id.actTypeFilter);
        actTypeFilter.setOnItemClickListener((parent, view, pos, id) -> {
            filterTypeId = pos == 0 ? null : types.get(pos - 1).id;
            reload();
        });

        adapter = new VisitorAdapter(this);
        RecyclerView rv = v.findViewById(R.id.rv);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        rv.setAdapter(adapter);

        etSearch.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable e) { reload(); }
        });
        chipGroup.setOnCheckedStateChangeListener((g, ids) -> reload());

        v.findViewById(R.id.fabAdd).setOnClickListener(x -> openForm(-1, "new"));
        return v;
    }

    @Override
    public void onResume() {
        super.onResume();
        loadTypeFilter();
        reload();
    }

    private void reload() {
        String status = null;
        int checked = chipGroup.getCheckedChipId();
        if (checked == R.id.chipActive) status = "active";
        else if (checked == R.id.chipInactive) status = "inactive";

        List<Visitor> list = dao.search(
                etSearch.getText() == null ? "" : etSearch.getText().toString(), status, filterTypeId);
        adapter.setItems(list);
        tvEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void openForm(long id, String mode) {
        Intent i = new Intent(requireContext(), VisitorFormActivity.class);
        i.putExtra(VisitorFormActivity.EXTRA_ID, id);
        i.putExtra(VisitorFormActivity.EXTRA_MODE, mode);
        startActivity(i);
    }

    @Override public void onView(Visitor v) { openForm(v.id, "view"); }
    @Override public void onEdit(Visitor v) { openForm(v.id, "edit"); }

    @Override
    public void onToggle(Visitor v) {
        String msg = v.isActive()
                ? "¿Dar de baja a " + v.name + "? Su historial de asistencias se conserva."
                : "¿Reactivar a " + v.name + "?";
        new AlertDialog.Builder(requireContext())
                .setTitle(v.isActive() ? "Dar de baja" : "Reactivar")
                .setMessage(msg)
                .setPositiveButton("Confirmar", (d, w) -> {
                    dao.setStatus(v.id, v.isActive() ? "inactive" : "active");
                    reload();
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void loadTypeFilter() {
        types = new VisitorTypeDao(requireContext()).list();

        List<String> names = new ArrayList<>();
        names.add("Todos los tipos");
        for (VisitorType t : types) names.add(t.name);
        actTypeFilter.setAdapter(new ArrayAdapter<>(
                requireContext(), android.R.layout.simple_list_item_1, names));

        // Conserva la selección; si ese tipo ya no existe, vuelve a "Todos"
        String label = "Todos los tipos";
        if (filterTypeId != null) {
            boolean found = false;
            for (VisitorType t : types) {
                if (t.id == filterTypeId.longValue()) { label = t.name; found = true; break; }
            }
            if (!found) filterTypeId = null;
        }
        actTypeFilter.setText(label, false);   // false = no filtrar la lista al poner el texto
    }
}