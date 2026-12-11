package com.app.attendencerecord.ui;

import android.Manifest;
import android.app.DatePickerDialog;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.app.attendencerecord.R;
import com.app.attendencerecord.db.AttendanceDao;
import com.app.attendencerecord.db.VisitorDao;
import com.app.attendencerecord.model.Attendance;
import com.app.attendencerecord.model.Visitor;
import com.app.attendencerecord.util.BitacoraWordExporter;
import com.app.attendencerecord.util.PhotoUtil;
import com.app.attendencerecord.util.SessionManager;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.textfield.TextInputLayout;
import com.journeyapps.barcodescanner.ScanContract;
import com.journeyapps.barcodescanner.ScanOptions;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class AttendancesFragment extends Fragment implements AttendanceAdapter.Listener {

    private AttendanceDao attendanceDao;
    private VisitorDao visitorDao;
    private SessionManager session;
    private AttendanceAdapter adapter;

    private Button btnDate;
    private TextView tvSummary, tvEmpty;

    private final SimpleDateFormat dateFmt = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
    private String selectedDate = dateFmt.format(new Date());

    private ActivityResultLauncher<ScanOptions> scanLauncher;
    private ActivityResultLauncher<String> wifiPermissionLauncher;

    @Override
    public void onCreate(@Nullable Bundle b) {
        super.onCreate(b);
        scanLauncher = registerForActivityResult(new ScanContract(), result -> {
            if (result.getContents() != null) handleScanned(result.getContents());
        });

        wifiPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(), granted -> {
                    if (!granted) {
                        Toast.makeText(requireContext(),
                                "Sin permiso no se puede crear la zona Wi-Fi automática; se usará la red que ya tengas activa",
                                Toast.LENGTH_LONG).show();
                    }
                    new ShareReportDialog(requireActivity(), attendanceDao, granted).show();
                });
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inf, @Nullable ViewGroup c, @Nullable Bundle b) {
        View v = inf.inflate(R.layout.fragment_attendances, c, false);
        attendanceDao = new AttendanceDao(requireContext());
        visitorDao = new VisitorDao(requireContext());
        session = new SessionManager(requireContext());

        btnDate = v.findViewById(R.id.btnDate);
        tvSummary = v.findViewById(R.id.tvSummary);
        tvEmpty = v.findViewById(R.id.tvEmpty);

        adapter = new AttendanceAdapter(this);
        RecyclerView rv = v.findViewById(R.id.rv);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        rv.setAdapter(adapter);

        v.findViewById(R.id.btnScan).setOnClickListener(x -> startScan());
        v.findViewById(R.id.btnManual).setOnClickListener(x -> showManualDialog());
        v.findViewById(R.id.btnExport).setOnClickListener(x -> showExportDialog());
        v.findViewById(R.id.btnShareReport).setOnClickListener(x -> startShareReport());
        btnDate.setOnClickListener(x -> pickDate());

        return v;
    }

    @Override
    public void onResume() {
        super.onResume();
        reload();
    }

    // ---------- Tabla ----------

    private boolean isToday() {
        return selectedDate.equals(dateFmt.format(new Date()));
    }

    private void reload() {
        btnDate.setText(isToday() ? "Hoy" : selectedDate);
        List<Attendance> list = attendanceDao.listByDate(selectedDate, "");
        adapter.setItems(list, isToday());
        tvEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);

        int inside = 0;
        for (Attendance a : list) if (a.checkOutTime == null) inside++;
        tvSummary.setText(list.size() + " registros · " + inside + " sin salida");
    }

    private void pickDate() {
        Calendar cal = Calendar.getInstance();
        try {
            cal.setTime(dateFmt.parse(selectedDate));
        } catch (Exception ignored) {
        }
        new DatePickerDialog(requireContext(), (view, y, m, d) -> {
            selectedDate = String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d);
            reload();
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show();
    }

    @Override
    public void onCheckout(Attendance a) {
        new AlertDialog.Builder(requireContext()).setTitle("Registrar salida").setMessage("¿Registrar la salida de " + a.visitorName + "?").setPositiveButton("Confirmar", (d, w) -> {
            attendanceDao.checkOut(a.id, session.getUserId());
            reload();
        }).setNegativeButton("Cancelar", null).show();
    }

    // ---------- Escáner QR ----------

    private void startScan() {
        ScanOptions opts = new ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setPrompt("Apunta al QR del visitante").setBeepEnabled(true).setBarcodeImageEnabled(false);
        scanLauncher.launch(opts);
    }

    private void handleScanned(String code) {
        Visitor v = visitorDao.getByToken(code.trim());
        if (v == null) {
            showMessage("QR no reconocido", "Este código no pertenece a ningún visitante.", true);
        } else {
            register(v, true);
        }
    }

    // ---------- Agregar manual (código o descripción) ----------

    private void showManualDialog() {
        EditText et = new EditText(requireContext());
        et.setHint("Código QR, nombre o teléfono");
        et.setSingleLine(true);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);

        AlertDialog dialog = new AlertDialog.Builder(requireContext()).setTitle("Agregar asistencia").setView(et, pad, pad / 2, pad, 0).setPositiveButton("Buscar", null).setNegativeButton("Cancelar", null).create();
        dialog.show();

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(x -> {
            String text = et.getText().toString().trim();
            if (text.isEmpty()) {
                et.setError("Escribe algo para buscar");
                return;
            }
            dialog.dismiss();
            searchManual(text);
        });
    }


    private void searchManual(String text) {

        // Buscar primero por token QR
        Visitor byToken = visitorDao.getByToken(text);

        if (byToken != null) {

            // Validar que el visitante esté activo
            if (!"active".equalsIgnoreCase(byToken.status)) {
                Toast.makeText(
                        requireContext(),
                        "El visitante se encuentra inactivo",
                        Toast.LENGTH_LONG
                ).show();
                return;
            }

            register(byToken, false);
            return;
        }

        // Buscar por nombre, teléfono, correo o tipo de visitante
        // El tercer parámetro null indica que no se filtra por tipo
        List<Visitor> found = visitorDao.search(text, "active", null);

        if (found.isEmpty()) {
            Toast.makeText(
                    requireContext(),
                    "No se encontró ningún visitante activo",
                    Toast.LENGTH_LONG
            ).show();
            return;
        }

        String[] labels = new String[found.size()];

        for (int i = 0; i < found.size(); i++) {

            Visitor v = found.get(i);

            labels[i] = v.name +
                    (v.phone != null && !v.phone.isEmpty()
                            ? "  ·  " + v.phone
                            : "");
        }

        new AlertDialog.Builder(requireContext())
                .setTitle("Selecciona al visitante")
                .setItems(labels, (dialog, which) -> {
                    register(found.get(which), false);
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }


    private void register(Visitor v, boolean fromScan) {

        if (!v.isActive()) {
            showMessage("Visitante dado de baja", v.name + " está inactivo y no puede registrar asistencia.", fromScan);
            return;
        }

        try {
            if (attendanceDao.hasOpenToday(v.id)) {

                // SALIDA
                AttendanceDao.Result r = attendanceDao.checkOutVisitor(v.id, session.getUserId());

                if (r == null) {
                    Toast.makeText(requireContext(), "No se pudo registrar la salida.", Toast.LENGTH_LONG).show();
                    return;
                }

                reload();

                // El último argumento debe ser false: es una salida.
                showCard(v, fromScan, r.time, false, false);

            } else {

                // ENTRADA: mostrar formulario.
                showCard(v, fromScan, null, true, true);
            }

        } catch (Exception e) {
            Toast.makeText(requireContext(), "Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    /**
     * Tarjeta de resultado.
     * showForm = true  → formulario de entrada (motivo, observaciones) y botón "Registrar entrada".
     * showForm = false → resultado ya registrado; isCheckIn indica si fue entrada o salida.
     */
    private void showCard(Visitor v, boolean fromScan, String time, boolean showForm, boolean isCheckIn) {
        View view = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_attendance_result, null);
        AlertDialog dialog = new AlertDialog.Builder(requireContext()).setView(view).create();

        // Foto y nombre
        ((TextView) view.findViewById(R.id.tvVisitorName)).setText(v.name);
        ImageView iv = view.findViewById(R.id.ivResultPhoto);
        Bitmap bmp = PhotoUtil.load(v.photoPath, 192);
        if (bmp != null) iv.setImageBitmap(bmp);

        String type = v.visitorTypeName != null ? v.visitorTypeName : "Sin tipo";
        ((TextView) view.findViewById(R.id.tvVisitorType)).setText(type);

        if (showForm) {
            bindForm(view, dialog, v, fromScan, type);
        } else {
            bindResult(view, dialog, fromScan, time, type, isCheckIn);
        }

        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
    }

    /**
     * Estado 1: formulario de entrada.
     */
    private void bindForm(View view, AlertDialog dialog, Visitor v, boolean fromScan, String type) {
        dialog.setCanceledOnTouchOutside(false);   // evita perder lo escrito por un toque fuera

        setBadge(view, "REGISTRAR ENTRADA", "#E6F2ED", "#006341");
        ((TextView) view.findViewById(R.id.tvResultDetail)).setText("Completa los datos de la visita");

        view.findViewById(R.id.layoutForm).setVisibility(View.VISIBLE);
        view.findViewById(R.id.btnScanNext).setVisibility(View.GONE);

        MaterialButton btnConfirm = view.findViewById(R.id.btnConfirm);
        MaterialButton btnClose = view.findViewById(R.id.btnClose);
        btnConfirm.setVisibility(View.VISIBLE);
        btnClose.setText("Cancelar");
        btnClose.setOnClickListener(x -> dialog.dismiss());

        TextInputLayout tilMotivo = view.findViewById(R.id.tilMotivo);
        EditText etMotivo = view.findViewById(R.id.etMotivo);
        EditText etObs = view.findViewById(R.id.etObs);

        btnConfirm.setOnClickListener(x -> {
            String motivo = etMotivo.getText().toString().trim();
            String obs = etObs.getText().toString().trim();

            if (motivo.isEmpty()) {
                tilMotivo.setError("Escribe el motivo de la visita");
                return;
            }
            tilMotivo.setError(null);

            try {
                AttendanceDao.Result r = attendanceDao.checkIn(v.id, session.getUserId(), motivo, obs.isEmpty() ? null : obs);   // observaciones puede ser null
                if (r == null) {
                    Toast.makeText(requireContext(), "Este visitante ya tiene una entrada abierta hoy", Toast.LENGTH_LONG).show();
                    dialog.dismiss();
                    reload();
                    return;
                }
                reload();
                // La misma tarjeta pasa a mostrar el resultado
                view.findViewById(R.id.layoutForm).setVisibility(View.GONE);
                btnConfirm.setVisibility(View.GONE);
                bindResult(view, dialog, fromScan, r.time, type, true);
            } catch (Exception e) {
                Toast.makeText(requireContext(), "Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    /**
     * Estado 2: entrada o salida ya registrada (sin formulario).
     */
    private void bindResult(View view, AlertDialog dialog, boolean fromScan, String time, String type, boolean isCheckIn) {
        dialog.setCanceledOnTouchOutside(true);
        view.findViewById(R.id.layoutForm).setVisibility(View.GONE);
        view.findViewById(R.id.btnConfirm).setVisibility(View.GONE);

        if (isCheckIn) setBadge(view, "ENTRADA REGISTRADA", "#E6F2ED", "#006341");
        else setBadge(view, "SALIDA REGISTRADA", "#FBF3DF", "#8A5A00");

        ((TextView) view.findViewById(R.id.tvResultDetail)).setText(time + "  ·  " + type);

        MaterialButton btnClose = view.findViewById(R.id.btnClose);
        btnClose.setText("Cerrar");
        btnClose.setOnClickListener(x -> dialog.dismiss());

        MaterialButton btnNext = view.findViewById(R.id.btnScanNext);
        if (fromScan) {
            btnNext.setVisibility(View.VISIBLE);
            btnNext.setOnClickListener(x -> {
                dialog.dismiss();
                startScan();
            });
        } else {
            btnNext.setVisibility(View.GONE);
        }
    }

    private void setBadge(View view, String text, String bgColor, String textColor) {
        ((MaterialCardView) view.findViewById(R.id.badgeContainer)).setCardBackgroundColor(Color.parseColor(bgColor));
        TextView tv = view.findViewById(R.id.tvBadge);
        tv.setText(text);
        tv.setTextColor(Color.parseColor(textColor));
    }

    private void showResult(Visitor v, boolean isCheckIn, String timeText, boolean fromScan) {
        View view = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_attendance_result, null);

        com.google.android.material.card.MaterialCardView badgeContainer = view.findViewById(R.id.badgeContainer);
        TextView tvBadge = view.findViewById(R.id.tvBadge);
        com.google.android.material.imageview.ShapeableImageView ivPhoto = view.findViewById(R.id.ivResultPhoto);
        TextView tvName = view.findViewById(R.id.tvVisitorName);
        TextView tvDetail = view.findViewById(R.id.tvResultDetail);
        View btnScanNext = view.findViewById(R.id.btnScanNext);
        View btnClose = view.findViewById(R.id.btnClose);

        if (isCheckIn) {
            tvBadge.setText("ENTRADA REGISTRADA");
            tvBadge.setTextColor(0xFF006341);
            badgeContainer.setCardBackgroundColor(0xFFE6F2ED);
        } else {
            tvBadge.setText("SALIDA REGISTRADA");
            tvBadge.setTextColor(0xFF17364D);
            badgeContainer.setCardBackgroundColor(0xFFE8EEF2);
        }

        Bitmap bmp = PhotoUtil.load(v.photoPath, 160);
        if (bmp != null) {
            ivPhoto.setImageBitmap(bmp);
        }

        tvName.setText(v.name);
        tvDetail.setText(timeText);

        AlertDialog dialog = new AlertDialog.Builder(requireContext()).setView(view).create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        }

        btnScanNext.setVisibility(fromScan ? View.VISIBLE : View.GONE);
        btnScanNext.setOnClickListener(x -> {
            dialog.dismiss();
            startScan();
        });
        btnClose.setOnClickListener(x -> dialog.dismiss());

        dialog.show();
    }

    private void showMessage(String title, String msg, boolean offerRescan) {
        AlertDialog.Builder b = new AlertDialog.Builder(requireContext()).setTitle(title).setMessage(msg).setNeutralButton("Cerrar", null);
        if (offerRescan) b.setPositiveButton("Escanear de nuevo", (d, w) -> startScan());
        b.show();
    }

    // ---------- Exportar ----------

    private void showExportDialog() {
        final String[] range = {selectedDate, selectedDate};
        int pad = (int) (20 * getResources().getDisplayMetrics().density);

        LinearLayout box = new LinearLayout(requireContext());
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad / 2, pad, 0);

        Button bFrom = new Button(requireContext());
        Button bTo = new Button(requireContext());
        bFrom.setText("Desde: " + range[0]);
        bTo.setText("Hasta: " + range[1]);
        bFrom.setOnClickListener(x -> pickRangeDate(range, 0, bFrom, "Desde: "));
        bTo.setOnClickListener(x -> pickRangeDate(range, 1, bTo, "Hasta: "));
        box.addView(bFrom);
        box.addView(bTo);

        new AlertDialog.Builder(requireContext()).setTitle("Exportar asistencias").setView(box).setPositiveButton("Exportar", (d, w) -> exportRange(range[0], range[1])).setNegativeButton("Cancelar", null).show();
    }

    private void pickRangeDate(String[] range, int idx, Button btn, String prefix) {
        Calendar cal = Calendar.getInstance();
        try {
            cal.setTime(dateFmt.parse(range[idx]));
        } catch (Exception ignored) {
        }
        new DatePickerDialog(requireContext(), (view, y, m, d) -> {
            range[idx] = String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d);
            btn.setText(prefix + range[idx]);
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void exportRange(String from, String to) {
        if (from.compareTo(to) > 0) {
            Toast.makeText(requireContext(), "La fecha inicial no puede ser mayor a la final", Toast.LENGTH_LONG).show();
            return;
        }
        List<String[]> rows = attendanceDao.listForExport(from, to);
        if (rows.isEmpty()) {
            Toast.makeText(requireContext(), "No hay asistencias en ese rango", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            Map<String, List<String[]>> porDia = new LinkedHashMap<>();
            for (String[] r : rows) {
                List<String[]> lista = porDia.get(r[0]);
                if (lista == null) {
                    lista = new ArrayList<>();
                    porDia.put(r[0], lista);
                }
                lista.add(r);
            }

            List<File> archivos = new ArrayList<>();
            for (Map.Entry<String, List<String[]>> e : porDia.entrySet()) {
                archivos.add(BitacoraWordExporter.write(requireContext(), BitacoraWordExporter.fromCsvRows(e.getValue()), e.getKey()));
            }
            BitacoraWordExporter.shareAll(requireContext(), archivos);
        } catch (Exception e) {
            Toast.makeText(requireContext(), "Error al exportar: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private static String wifiPermission() {
        return Build.VERSION.SDK_INT >= 33
                ? "android.permission.NEARBY_WIFI_DEVICES"
                : Manifest.permission.ACCESS_FINE_LOCATION;
    }
    private void startShareReport() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            new ShareReportDialog(requireActivity(), attendanceDao, false).show();
        } else if (ContextCompat.checkSelfPermission(requireContext(), wifiPermission())
                == PackageManager.PERMISSION_GRANTED) {
            new ShareReportDialog(requireActivity(), attendanceDao, true).show();
        } else {
            wifiPermissionLauncher.launch(wifiPermission());
        }
    }
}