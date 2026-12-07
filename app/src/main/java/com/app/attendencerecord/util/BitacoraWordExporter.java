package com.app.attendencerecord.util;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import androidx.core.content.FileProvider;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Llena la plantilla "Bitácora de caseta de vigilancia" (.docx) sin librerías externas.
 * Un .docx es un ZIP; solo se reescribe word/document.xml y se copia lo demás tal cual.
 *
 * La tabla "1. REGISTRO DE INGRESOS Y SALIDAS" crece sola: una fila por registro,
 * sin límite, conservando el estilo de la plantilla (sombreado alternado, bordes, etc.).
 *
 * Plantilla: app/src/main/assets/Bitacora_Caseta_Vigilancia_PEMEX.docx
 */
public class BitacoraWordExporter {

    private static final String TEMPLATE_ASSET = "Bitacora_Caseta_Vigilancia_PEMEX.docx";
    private static final String MIME_DOCX =
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document";

    /** Texto del encabezado que identifica la tabla de registros dentro del XML. */
    private static final String TABLE_MARKER = "Nombre completo del visitante";

    /** Filas mínimas a mostrar (la plantilla trae 10). Pon 0 si no quieres filas vacías. */
    private static final int MIN_ROWS = 10;

    // Índices de columna de la tabla (0 = N.º, 1 = Nombre, 2 = Tipo, 3 = Motivo,
    // 4 = Hora llegada, 5 = Hora salida, 6 = Ingeniero, 7 = Observaciones)
    private static final int COL_NUM = 0;
    private static final int COL_VISITANTE = 1;
    private static final int COL_TIPO = 2;
    private static final int COL_MOTIVO = 3;
    private static final int COL_LLEGADA = 4;
    private static final int COL_SALIDA = 5;
    private static final int COL_INGENIERO = 6;
    private static final int COL_OBSERVACIONES = 7;

    /** Marcadores del encabezado de la plantilla (se reemplaza el párrafo completo). */
    private static final String PH_FECHA = "FECHA";
    private static final String PH_TURNO = "TURNO";

    private static final Pattern PARA = Pattern.compile("<w:p(?:\\s[^>]*?)?(?<!/)>.*?</w:p>", Pattern.DOTALL);
    private static final Pattern TEXT = Pattern.compile("<w:t(?:\\s[^>]*)?>(.*?)</w:t>", Pattern.DOTALL);
    private static final Pattern PPR = Pattern.compile("<w:pPr>.*?</w:pPr>", Pattern.DOTALL);
    private static final Pattern FIRST_RUN = Pattern.compile("<w:r(?:\\s[^>]*)?>\\s*(<w:rPr>.*?</w:rPr>)?", Pattern.DOTALL);
    private static final Pattern ROW = Pattern.compile("<w:tr[ >].*?</w:tr>", Pattern.DOTALL);
    private static final Pattern CELL = Pattern.compile("<w:tc>.*?</w:tc>", Pattern.DOTALL);
    private static final Pattern PARA_IDS = Pattern.compile(" w14:(paraId|textId)=\"[^\"]*\"");
    private static final String[] TIME_INPUT_PATTERNS = {
            "HH:mm:ss",
            "HH:mm",
            "H:mm:ss",
            "H:mm",
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd HH:mm",
            "dd/MM/yyyy HH:mm:ss",
            "dd/MM/yyyy HH:mm"
    };

    static String formatTime12h(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return "";

        for (String pattern : TIME_INPUT_PATTERNS) {
            try {
                SimpleDateFormat parser = new SimpleDateFormat(pattern, Locale.US);
                parser.setLenient(false);
                Date parsed = parser.parse(trimmed);
                if (parsed != null) {
                    SimpleDateFormat formatter = new SimpleDateFormat("hh:mm a", Locale.US);
                    return formatter.format(parsed); // Ej. "12:00 PM", "12:00 AM", "03:45 PM"
                }
            } catch (Exception ignored) {
                // Intenta con el siguiente formato
            }
        }
        return trimmed;
    }

    /** Un renglón de la bitácora. Todo es texto; null o "" deja la celda vacía. */
    public static class Registro {
        public final String visitante;
        public final String tipo;
        public final String motivo;
        public final String horaLlegada;
        public final String horaSalida;
        public final String ingeniero;
        public final String observaciones;

        public Registro(String visitante, String tipo, String motivo,
                        String horaLlegada, String horaSalida,
                        String ingeniero, String observaciones) {
            this.visitante = visitante;
            this.tipo = tipo;
            this.motivo = motivo;
            this.horaLlegada = horaLlegada;
            this.horaSalida = horaSalida;
            this.ingeniero = ingeniero;
            this.observaciones = observaciones;
        }
    }

    /**
     * Convierte una fila de AttendanceDao.listForExport(...):
     * [0]Fecha [1]Visitante [2]Teléfono [3]Tipo de visitante [4]Motivo
     * [5]Hora entrada [6]Hora salida [7]Duración [8]Ingeniero a cargo
     * [9]Observaciones [10]Registró salida
     */
    public static Registro fromCsvRow(String[] r) {
        return new Registro(r[1], r[3], r[4], r[5], r[6], r[8], r[9]);
    }

    public static List<Registro> fromCsvRows(List<String[]> rows) {
        List<Registro> out = new ArrayList<>();
        for (String[] r : rows) out.add(fromCsvRow(r));
        return out;
    }

    /**
     * Turno según la hora: 07:00-14:59 Matutino, 15:00-22:59 Vespertino, 23:00-06:59 Nocturno.
     */
    public static String turnoDeHora(int hora) {
        if (hora >= 7 && hora < 15) return "Matutino";
        if (hora >= 15 && hora < 23) return "Vespertino";
        return "Nocturno";
    }

    /**
     * Genera el .docx en cache/exports/. Llamar fuera del hilo principal.
     * @param fecha solo se usa para el nombre del archivo (ej. "2026-12-06").
     *              En el Word, "Fecha" lleva el día en que se genera y "Turno" el turno de esa hora.
     */
    public static File write(Context ctx, List<Registro> registros, String fecha) throws IOException {
        File dir = new File(ctx.getCacheDir(), "exports");
        if (!dir.exists()) dir.mkdirs();
        File f = new File(dir, "bitacora_caseta_" + fecha + ".docx");

        try (InputStream in = ctx.getAssets().open(TEMPLATE_ASSET);
             OutputStream out = new FileOutputStream(f)) {
            String hoy = new SimpleDateFormat("dd/MM/yyyy", Locale.US).format(new Date());
            String turno = turnoDeHora(Calendar.getInstance().get(Calendar.HOUR_OF_DAY));
            fill(in, out, registros, hoy, turno);
        }
        return f;
    }

    // ------------------------------------------------------------------ núcleo (Java puro)

    static void fill(InputStream template, OutputStream out, List<Registro> registros,
                     String fecha, String turno) throws IOException {
        ZipInputStream zin = new ZipInputStream(template);
        ZipOutputStream zout = new ZipOutputStream(out);
        try {
            byte[] buf = new byte[8192];
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                if (e.isDirectory()) continue;

                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                int n;
                while ((n = zin.read(buf)) > 0) bos.write(buf, 0, n);
                byte[] data = bos.toByteArray();

                if ("word/document.xml".equals(e.getName())) {
                    String xml = new String(data, StandardCharsets.UTF_8);
                    data = buildDocument(xml, registros, fecha, turno).getBytes(StandardCharsets.UTF_8);
                }
                zout.putNextEntry(new ZipEntry(e.getName()));
                zout.write(data);
                zout.closeEntry();
            }
            zout.finish();
        } finally {
            zin.close();
            zout.close();
        }
    }


    private static String buildDocument(String xml, List<Registro> registros,
                                        String fecha, String turno) throws IOException {
        int marker = xml.indexOf(TABLE_MARKER);
        if (marker < 0) throw new IOException("No se encontró la tabla de registros en la plantilla");
        int tStart = xml.lastIndexOf("<w:tbl>", marker);
        int tEnd = xml.indexOf("</w:tbl>", marker) + "</w:tbl>".length();
        String table = xml.substring(tStart, tEnd);

        // Separa: encabezado de tabla | filas | cierre
        List<String> rows = new ArrayList<>();
        int firstRowStart = -1, lastRowEnd = -1;
        Matcher m = ROW.matcher(table);
        while (m.find()) {
            if (firstRowStart < 0) firstRowStart = m.start();
            lastRowEnd = m.end();
            rows.add(m.group());
        }
        if (rows.size() < 3) throw new IOException("La tabla de la plantilla debe tener encabezado y 2 filas modelo");

        String head = table.substring(0, firstRowStart);
        String tail = table.substring(lastRowEnd);

        // Encabezado: se repite en cada página y no se parte
        String header = rows.get(0).replaceFirst("<w:trPr>", "<w:trPr><w:cantSplit/><w:tblHeader/>");

        // Filas modelo: fila 1 (sin sombra) y fila 2 (sombreada) -> se alternan
        String[] proto = {rows.get(1), rows.get(2)};

        StringBuilder sb = new StringBuilder(head).append(header);
        int total = Math.max(MIN_ROWS, registros.size());
        for (int i = 0; i < total; i++) {
            Registro r = i < registros.size() ? registros.get(i) : null;
            sb.append(buildRow(proto[i % 2], i + 1, r));
        }
        sb.append(tail);

        // Encabezado (todo lo que está antes de la tabla): fecha y turno
        String before = xml.substring(0, tStart);
        before = replacePlaceholder(before, PH_FECHA, fecha);
        before = replacePlaceholder(before, PH_TURNO, turno);

        return before + sb + xml.substring(tEnd);
    }

    /**
     * Reemplaza el primer párrafo cuyo texto completo sea el marcador (aunque Word lo haya
     * partido en varios runs). Conserva el formato del primer run. No toca párrafos donde
     * el marcador es solo una parte, como "ENTREGA EL TURNO".
     */
    private static String replacePlaceholder(String region, String placeholder, String value) {
        Matcher m = PARA.matcher(region);
        while (m.find()) {
            String p = m.group();
            StringBuilder plain = new StringBuilder();
            Matcher t = TEXT.matcher(p);
            while (t.find()) plain.append(t.group(1));
            if (!placeholder.equalsIgnoreCase(plain.toString().trim())) continue;

            String openTag = p.substring(0, p.indexOf('>') + 1);
            Matcher pp = PPR.matcher(p);
            String ppr = pp.find() ? pp.group() : "";
            Matcher rr = FIRST_RUN.matcher(p);
            String rpr = (rr.find() && rr.group(1) != null) ? rr.group(1) : "";

            String nuevo = openTag + ppr + "<w:r>" + rpr
                    + "<w:t xml:space=\"preserve\">" + esc(value) + "</w:t></w:r></w:p>";
            return region.substring(0, m.start()) + nuevo + region.substring(m.end());
        }
        return region;   // marcador no encontrado: se deja la plantilla como está
    }

    private static String buildRow(String proto, int numero, Registro r) {
        // Quita ids de párrafo para no duplicarlos y evita que la fila se parta entre páginas
        String row = PARA_IDS.matcher(proto).replaceAll("");
        row = row.replaceFirst("<w:trPr>", "<w:trPr><w:cantSplit/>");

        StringBuilder sb = new StringBuilder();
        Matcher m = CELL.matcher(row);
        int last = 0, col = 0;
        while (m.find()) {
            sb.append(row, last, m.start());
            String cell = m.group();
            switch (col) {
                case COL_NUM:           cell = setText(cell, String.valueOf(numero)); break;
                case COL_VISITANTE:     if (r != null) cell = setText(cell, r.visitante); break;
                case COL_TIPO:          if (r != null) cell = setText(cell, r.tipo); break;
                case COL_MOTIVO:        if (r != null) cell = setText(cell, r.motivo); break;
                case COL_LLEGADA:       if (r != null) cell = setText(cell, formatTime12h(r.horaLlegada)); break;
                case COL_SALIDA:        if (r != null) cell = setText(cell, formatTime12h(r.horaSalida)); break;
                case COL_INGENIERO:     if (r != null) cell = setText(cell, r.ingeniero); break;
                case COL_OBSERVACIONES: if (r != null) cell = setText(cell, r.observaciones); break;
                default: break;
            }
            sb.append(cell);
            last = m.end();
            col++;
        }
        sb.append(row, last, row.length());
        return sb.toString();
    }

    /** Conserva las propiedades de la celda (ancho, sombra, márgenes) y reemplaza su contenido. */
    private static String setText(String cell, String text) {
        int end = cell.indexOf("</w:tcPr>") + "</w:tcPr>".length();
        return cell.substring(0, end)
                + "<w:p><w:r><w:rPr><w:sz w:val=\"14\"/></w:rPr>"
                + "<w:t xml:space=\"preserve\">" + esc(text) + "</w:t></w:r></w:p></w:tc>";
    }

    private static String esc(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&': sb.append("&amp;"); break;
                case '<': sb.append("&lt;"); break;
                case '>': sb.append("&gt;"); break;
                case '"': sb.append("&quot;"); break;
                default:  sb.append(c < 0x20 ? ' ' : c);   // saltos de línea / control -> espacio
            }
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ compartir

    public static void share(Context ctx, File file) {
        Uri uri = FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".fileprovider", file);
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType(MIME_DOCX);
        i.putExtra(Intent.EXTRA_STREAM, uri);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        ctx.startActivity(Intent.createChooser(i, "Exportar bitácora"));
    }

    /** Comparte uno o varios .docx en una sola acción. */
    public static void shareAll(Context ctx, List<File> files) {
        if (files.size() == 1) { share(ctx, files.get(0)); return; }

        ArrayList<Uri> uris = new ArrayList<>();
        for (File f : files) {
            uris.add(FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".fileprovider", f));
        }
        Intent i = new Intent(Intent.ACTION_SEND_MULTIPLE);
        i.setType(MIME_DOCX);
        i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        ctx.startActivity(Intent.createChooser(i, "Exportar bitácora"));
    }
}