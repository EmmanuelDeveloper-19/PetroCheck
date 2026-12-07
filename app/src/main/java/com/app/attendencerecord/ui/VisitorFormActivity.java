package com.app.attendencerecord.ui;


import android.Manifest;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.util.Patterns;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;

import com.app.attendencerecord.R;
import com.app.attendencerecord.db.VisitorDao;
import com.app.attendencerecord.db.VisitorTypeDao;
import com.app.attendencerecord.model.Visitor;
import com.app.attendencerecord.model.VisitorType;
import com.app.attendencerecord.util.PhotoUtil;
import com.app.attendencerecord.util.QrUtil;
import com.app.attendencerecord.util.SessionManager;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class VisitorFormActivity extends AppCompatActivity {

    public static final String EXTRA_ID = "visitor_id";
    public static final String EXTRA_MODE = "mode";   // new | edit | view

    private VisitorDao dao;
    private Visitor visitor;           // null en modo "new"
    private String mode;

    private TextInputEditText etName, etAge, etPhone, etEmail;
    private ImageView ivPhoto;

    private String originalPhotoPath;  // la que ya estaba guardada
    private String currentPhotoPath;   // la que se ve ahora
    private File pendingCameraFile;
    private boolean saved = false;

    private TextInputLayout tilType;
    private MaterialAutoCompleteTextView actType;
    private List<VisitorType> types = new ArrayList<>();
    private Long selectedTypeId;

    private ActivityResultLauncher<Uri> cameraLauncher;
    private ActivityResultLauncher<String> galleryLauncher;
    private ActivityResultLauncher<String> cameraPermissionLauncher;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.acitivity_visitor_form);
        dao = new VisitorDao(this);

        mode = getIntent().getStringExtra(EXTRA_MODE);
        long id = getIntent().getLongExtra(EXTRA_ID, -1);

        etName = findViewById(R.id.etName);
        etPhone = findViewById(R.id.etPhone);
        etEmail = findViewById(R.id.etEmail);
        ivPhoto = findViewById(R.id.ivPhoto);

        tilType = findViewById(R.id.tilType);
        actType = findViewById(R.id.actType);
        setupTypes();

        setupLaunchers();

        if (!"new".equals(mode)) {
            visitor = dao.getById(id);
            if (visitor == null) { finish(); return; }
            fillForm();
        }

        if(visitor != null){
            Button btnQr = findViewById(R.id.btnQr);
            btnQr.setVisibility(View.VISIBLE);
            btnQr.setOnClickListener(v -> showQr());
        }

        boolean readOnly = "view".equals(mode);
        setTitle(readOnly ? "Detalle del visitante" : "edit".equals(mode) ? "Editar visitante" : "Nuevo visitante");
        if (readOnly) applyReadOnly();

        findViewById(R.id.btnCamera).setOnClickListener(v -> cameraPermissionLauncher.launch(Manifest.permission.CAMERA));
        findViewById(R.id.btnGallery).setOnClickListener(v -> galleryLauncher.launch("image/*"));
        findViewById(R.id.btnSave).setOnClickListener(v -> save());
    }

    private void setupLaunchers() {
        cameraPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(), granted -> {
                    if (granted) launchCamera();
                    else Toast.makeText(this, "Se necesita permiso de cámara", Toast.LENGTH_SHORT).show();
                });

        cameraLauncher = registerForActivityResult(new ActivityResultContracts.TakePicture(), ok -> {
            if (ok && pendingCameraFile != null) setNewPhoto(pendingCameraFile.getAbsolutePath());
            else if (pendingCameraFile != null) pendingCameraFile.delete();
        });

        galleryLauncher = registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
            if (uri == null) return;
            try { setNewPhoto(PhotoUtil.copyFromUri(this, uri)); }
            catch (Exception e) { Toast.makeText(this, "No se pudo cargar la imagen", Toast.LENGTH_SHORT).show(); }
        });
    }

    private void launchCamera() {
        pendingCameraFile = PhotoUtil.newPhotoFile(this);
        Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", pendingCameraFile);
        cameraLauncher.launch(uri);
    }

    /** Reemplaza la foto actual; si ya había una nueva sin guardar, la borra. */
    private void setNewPhoto(String path) {
        if (currentPhotoPath != null && !currentPhotoPath.equals(originalPhotoPath)) {
            PhotoUtil.delete(currentPhotoPath);
        }
        currentPhotoPath = path;
        showPhoto();
    }

    private void showPhoto() {
        Bitmap bmp = PhotoUtil.load(currentPhotoPath, 400);
        if (bmp != null) ivPhoto.setImageBitmap(bmp);
        else ivPhoto.setImageResource(android.R.drawable.ic_menu_myplaces);
    }

    private void fillForm() {
        etName.setText(visitor.name);
        etPhone.setText(visitor.phone);
        etEmail.setText(visitor.email);
        originalPhotoPath = visitor.photoPath;
        currentPhotoPath = visitor.photoPath;
        showPhoto();
        if (visitor.visitorTypeId != null) {
            selectedTypeId = visitor.visitorTypeId;
            actType.setText(visitor.visitorTypeName, false);
        }
    }

    private void applyReadOnly() {
        for (TextInputEditText et : new TextInputEditText[]{etName, etPhone, etEmail}) {
            et.setEnabled(false);
            tilType.setEnabled(false);
        }
        findViewById(R.id.photoButtons).setVisibility(View.GONE);
        ((Button) findViewById(R.id.btnSave)).setVisibility(View.GONE);

        TextView info = findViewById(R.id.tvInfo);
        info.setVisibility(View.VISIBLE);
        info.setText("Estado: " + (visitor.isActive() ? "Activo" : "Inactivo")
                + "\nRegistrado: " + visitor.createdAt
                + "\nToken QR: " + visitor.qrToken);
    }

    private void save() {
        String name = text(etName);
        String phone = text(etPhone);
        String email = text(etEmail);

        if (name.isEmpty()) { etName.setError("El nombre es obligatorio"); return; }
        if (selectedTypeId == null) {
            tilType.setError(types.isEmpty()
                    ? "Primero crea un tipo en la sección Tipos"
                    : "Selecciona un tipo");
            return;
        }

        Integer age = null;

        if (!email.isEmpty() && !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            etEmail.setError("Correo no válido"); return;
        }

        Visitor v = visitor != null ? visitor : new Visitor();
        v.name = name;
        v.phone = phone.isEmpty() ? null : phone;
        v.email = email.isEmpty() ? null : email;
        v.photoPath = currentPhotoPath;
        v.visitorTypeId = selectedTypeId;

        try {
            if (visitor == null) {
                v.qrToken = UUID.randomUUID().toString();           // CHAR(36)
                v.registeredBy = new SessionManager(this).getUserId();
                dao.insert(v);
            } else {
                dao.update(v);
                // Si cambió la foto, borra la anterior del dispositivo
                if (originalPhotoPath != null && !originalPhotoPath.equals(currentPhotoPath)) {
                    PhotoUtil.delete(originalPhotoPath);
                }
            }
            saved = true;
            Toast.makeText(this, "Guardado", Toast.LENGTH_SHORT).show();
            finish();
        } catch (Exception e) {
            Toast.makeText(this, "Error al guardar: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private String text(TextInputEditText et) {
        return et.getText() == null ? "" : et.getText().toString().trim();
    }

    private void showQr() {
        Bitmap bmp = QrUtil.generate(visitor.qrToken, visitor.name);
        if (bmp == null) {
            Toast.makeText(this, "No se pudo generar el QR", Toast.LENGTH_SHORT).show();
            return;
        }
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        ImageView iv = new ImageView(this);
        iv.setImageBitmap(bmp);
        iv.setAdjustViewBounds(true);
        iv.setPadding(pad, pad, pad, pad);
        iv.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        new AlertDialog.Builder(this)
                .setView(iv)
                .setPositiveButton("Compartir", (d, w) -> {
                    try {
                        boolean withPdf = QrUtil.share(this, bmp, visitor.name);
                        if (!withPdf) {
                            Toast.makeText(this,
                                    "Se compartió solo el QR: falta el PDF en la carpeta assets",
                                    Toast.LENGTH_LONG).show();
                        }
                    } catch (IOException e) {
                        Toast.makeText(this, "No se pudo compartir", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Cerrar", null)
                .show();
    }

    private void setupTypes() {
        types = new VisitorTypeDao(this).list();
        List<String> names = new ArrayList<>();
        for (VisitorType t : types) names.add(t.name);

        actType.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, names));
        actType.setOnItemClickListener((parent, view, pos, id) -> {
            selectedTypeId = types.get(pos).id;
            tilType.setError(null);
        });

        // Para un visitante nuevo, preselecciona el primero de la lista
        if ("new".equals(mode) && !types.isEmpty()) {
            selectedTypeId = types.get(0).id;
            actType.setText(types.get(0).name, false);   // false = no filtrar la lista
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // Si salió sin guardar, borra la foto nueva que quedó huérfana
        if (!saved && currentPhotoPath != null && !currentPhotoPath.equals(originalPhotoPath)) {
            PhotoUtil.delete(currentPhotoPath);
        }
    }
}