package com.app.attendencerecord.ui;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import com.app.attendencerecord.R;
import com.app.attendencerecord.db.AttendanceDao;

import com.app.attendencerecord.helper.HotspotHelper;
import com.app.attendencerecord.util.BitacoraWordExporter;
import com.app.attendencerecord.util.LocalFileServer;
import com.app.attendencerecord.util.NetUtil;
import com.google.android.material.button.MaterialButton;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.journeyapps.barcodescanner.BarcodeEncoder;
import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Comparte el reporte (bitácora Word) del día de hoy sin internet:
 *   1) genera el .docx, 2) crea la zona Wi-Fi de la app, 3) levanta el servidor web local,
 *   4) muestra el QR 1 (conectarse a la red) y el QR 2 (descargar el archivo).
 *
 * Todo se apaga al cerrar la ventana (o a los 10 minutos) y el archivo temporal se borra.
 */
public class ShareReportDialog {

    private static final long AUTO_CLOSE_MS = 10 * 60 * 1000L;
    private static final int IP_RETRIES = 12;       // 12 x 500 ms = 6 s esperando la IP de la zona Wi-Fi

    private final Activity activity;
    private final AttendanceDao dao;
    private final boolean useHotspot;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();

    private AlertDialog dialog;
    private View layoutLoading, layoutReady;
    private ProgressBar progress;
    private TextView tvStatus, tvStep, tvInfo, tvNote, tvDownloads;
    private ImageView ivQr;
    private MaterialButton btnNext, btnBack;

    private File reportFile;
    private LocalFileServer server;
    private HotspotHelper hotspot;
    private boolean closed;

    private String wifiQrText, wifiInfo, downloadUrl;
    private String hotspotProblem;     // por qué no se pudo crear la zona Wi-Fi (si falló)
    private boolean hasWifiStep;

    /** @param useHotspot false = no intentar crear la zona Wi-Fi (sin permiso o Android 7 o menor). */
    public ShareReportDialog(Activity activity, AttendanceDao dao, boolean useHotspot) {
        this.activity = activity;
        this.dao = dao;
        this.useHotspot = useHotspot && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O;
    }

    public void show() {
        View view = LayoutInflater.from(activity).inflate(R.layout.dialog_share_report, null);
        layoutLoading = view.findViewById(R.id.layoutLoading);
        layoutReady = view.findViewById(R.id.layoutReady);
        progress = view.findViewById(R.id.progress);
        tvStatus = view.findViewById(R.id.tvStatus);
        tvStep = view.findViewById(R.id.tvStep);
        tvInfo = view.findViewById(R.id.tvInfo);
        tvNote = view.findViewById(R.id.tvNote);
        tvDownloads = view.findViewById(R.id.tvDownloads);
        ivQr = view.findViewById(R.id.ivQr);
        btnNext = view.findViewById(R.id.btnNext);
        btnBack = view.findViewById(R.id.btnBack);

        dialog = new AlertDialog.Builder(activity).setView(view).create();
        dialog.setCanceledOnTouchOutside(false);          // evita cortar la compartición por un toque fuera
        dialog.setOnDismissListener(d -> cleanup());
        view.findViewById(R.id.btnStop).setOnClickListener(x -> dialog.dismiss());
        btnNext.setOnClickListener(x -> showStep(2));
        btnBack.setOnClickListener(x -> showStep(1));

        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            // La pantalla no debe apagarse: si el teléfono se bloquea, Android puede detener el servidor
            dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }

        main.postDelayed(() -> {
            if (!closed) {
                Toast.makeText(activity, "Tiempo agotado: se detuvo la compartición", Toast.LENGTH_LONG).show();
                dialog.dismiss();
            }
        }, AUTO_CLOSE_MS);

        setStatus("Generando el reporte de hoy…");
        prepareReport();
    }

    // ------------------------------------------------------------------ 1) reporte

    private void prepareReport() {
        bg.execute(() -> {
            try {
                String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
                List<String[]> rows = dao.listForExport(today, today);
                if (rows.isEmpty()) {
                    main.post(() -> fail("Hoy todavía no hay asistencias registradas."));
                    return;
                }
                File f = BitacoraWordExporter.write(
                        activity, BitacoraWordExporter.fromCsvRows(rows), today);
                main.post(() -> {
                    if (closed) { f.delete(); return; }
                    reportFile = f;
                    startNetwork();
                });
            } catch (Exception e) {
                main.post(() -> fail("No se pudo generar el reporte: " + e.getMessage()));
            }
        });
    }

    // ------------------------------------------------------------------ 2) red

    private void startNetwork() {
        if (closed) return;
        if (!useHotspot) {
            startServer(0, false);   // modo manual: se usa la red / zona Wi-Fi que ya tenga el teléfono
            return;
        }
        setStatus("Creando la zona Wi-Fi…");
        hotspot = new HotspotHelper(
                activity);
        hotspot.start(new HotspotHelper.Callback() {
            @Override
            public void onStarted(String ssid, String password, boolean wpa3) {

                if (closed) return;

                NetUtil.printNetworkInterfaces();

                wifiQrText = NetUtil.wifiQr(ssid, password, wpa3);

                wifiInfo = "Red: " + ssid +
                        (password.isEmpty() ? "" : "\nContraseña: " + password);

                startServer(0, true);
            }

            @Override
            public void onFailed(String reason) {
                if (closed) return;
                hotspotProblem = "No se pudo crear la zona Wi-Fi automática. " + reason;
                startServer(0, false);   // plan B: usar la red que ya esté activa
            }

            @Override
            public void onLost() {
                if (!closed) fail("La zona Wi-Fi se detuvo. Cierra esta ventana y vuelve a intentarlo.");
            }
        });
    }

    // ------------------------------------------------------------------ 3) servidor

    private void startServer(int attempt, boolean withWifiStep) {
        if (closed) return;
        String ip = NetUtil.findLocalIp();
        if (ip == null) {
            if (attempt < IP_RETRIES) {          // la zona Wi-Fi tarda un instante en recibir su IP
                main.postDelayed(() -> startServer(attempt + 1, withWifiStep), 500);
            } else {
                fail("No se encontró una red Wi-Fi activa en el teléfono.\n"
                        + "Activa la zona Wi-Fi desde Ajustes y vuelve a intentarlo.");
            }
            return;
        }
        setStatus("Iniciando el servidor…");
        bg.execute(() -> {
            try {
                LocalFileServer s = new LocalFileServer(reportFile,
                        count -> main.post(() -> onDownload(count)));
                int port = s.start();
                main.post(() -> {
                    if (closed) { s.stop(); return; }
                    server = s;
                    downloadUrl = NetUtil.url(ip, port, s.getPath());
                    showReady(withWifiStep);
                });
            } catch (IOException e) {
                main.post(() -> fail("No se pudo iniciar el servidor: " + e.getMessage()));
            }
        });
    }

    // ------------------------------------------------------------------ 4) QR

    private void showReady(boolean withWifiStep) {
        hasWifiStep = withWifiStep;
        layoutLoading.setVisibility(View.GONE);
        layoutReady.setVisibility(View.VISIBLE);

        if (!withWifiStep) {
            String note = (hotspotProblem != null ? hotspotProblem + "\n" : "")
                    + "Conecta el otro dispositivo a la zona Wi-Fi o a la red que tiene activa este teléfono.";
            tvNote.setText(note);
            tvNote.setVisibility(View.VISIBLE);
        }
        showStep(withWifiStep ? 1 : 2);
    }

    private void showStep(int step) {
        if (step == 1) {
            tvStep.setText("Paso 1 de 2 · Conectar a la red");
            ivQr.setImageBitmap(makeQr(wifiQrText));
            tvInfo.setText(wifiInfo + "\n\nEscanea este código con el otro dispositivo para unirse a la red.");
            btnNext.setVisibility(View.VISIBLE);
            btnBack.setVisibility(View.GONE);
        } else {
            tvStep.setText(hasWifiStep ? "Paso 2 de 2 · Descargar el reporte" : "Descargar el reporte");
            ivQr.setImageBitmap(makeQr(downloadUrl));
            tvInfo.setText(downloadUrl + "\n\nEscanea con la cámara: se abre el navegador y baja el archivo.");
            btnNext.setVisibility(View.GONE);
            btnBack.setVisibility(hasWifiStep ? View.VISIBLE : View.GONE);
        }
    }

    private Bitmap makeQr(String content) {
        try {
            return new BarcodeEncoder().encodeBitmap(content, BarcodeFormat.QR_CODE, 720, 720);
        } catch (WriterException e) {
            return null;
        }
    }

    private void onDownload(int count) {
        if (!closed) tvDownloads.setText("Descargas realizadas: " + count);
    }

    // ------------------------------------------------------------------ estados

    private void setStatus(String text) {
        layoutLoading.setVisibility(View.VISIBLE);
        layoutReady.setVisibility(View.GONE);
        progress.setVisibility(View.VISIBLE);
        tvStatus.setText(text);
    }

    private void fail(String message) {
        if (closed) return;
        layoutLoading.setVisibility(View.VISIBLE);
        layoutReady.setVisibility(View.GONE);
        progress.setVisibility(View.GONE);
        tvStatus.setText(message + (hotspotProblem != null ? "\n\n" + hotspotProblem : ""));
    }

    /** Apaga todo: servidor, zona Wi-Fi, hilos y el archivo temporal (tiene nombres de personas). */
    private void cleanup() {
        closed = true;
        main.removeCallbacksAndMessages(null);
        if (server != null) server.stop();
        if (hotspot != null) hotspot.stop();
        bg.shutdownNow();
        if (reportFile != null) reportFile.delete();
    }
    public void onStarted(
            String ssid,
            String password,
            boolean wpa3
    ) {}

}