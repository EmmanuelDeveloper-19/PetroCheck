package com.app.attendencerecord.util;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import androidx.core.content.FileProvider;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.List;

public class CsvExporter {

    private static final String[] HEADERS = {
            "Fecha", "Visitante", "Teléfono", "Hora entrada", "Hora salida",
            "Duración (min)", "Registró entrada", "Registró salida"
    };

    public static File write(Context ctx, List<String[]> rows, String from, String to) throws IOException {
        File dir = new File(ctx.getCacheDir(), "exports");
        if (!dir.exists()) dir.mkdirs();
        File f = new File(dir, "asistencias_" + from + "_a_" + to + ".csv");

        try (Writer w = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8)) {
            w.write('\uFEFF');   // BOM: sin esto Excel rompe los acentos
            writeRow(w, HEADERS, false);
            for (String[] r : rows) writeRow(w, r, true);
        }
        return f;
    }

    private static void writeRow(Writer w, String[] cols, boolean guard) throws IOException {
        for (int i = 0; i < cols.length; i++) {
            if (i > 0) w.write(',');
            // Columnas de nombres (1, 6, 7): evita que Excel interprete "=..." como fórmula
            w.write(escape(cols[i], guard && (i == 1 || i == 6 || i == 7)));
        }
        w.write("\r\n");
    }

    private static String escape(String s, boolean noFormula) {
        if (s == null) return "";
        if (noFormula && !s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0) s = "'" + s;
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    public static void share(Context ctx, File file) {
        Uri uri = FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".fileprovider", file);
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/csv");
        i.putExtra(Intent.EXTRA_STREAM, uri);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        ctx.startActivity(Intent.createChooser(i, "Exportar asistencias"));
    }
}