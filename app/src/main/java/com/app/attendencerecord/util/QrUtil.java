package com.app.attendencerecord.util;

import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;
import android.text.TextPaint;
import android.text.TextUtils;
import androidx.core.content.FileProvider;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.journeyapps.barcodescanner.BarcodeEncoder;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;

public class QrUtil {

    private static final String LINEAMIENTOS_ASSET = "Lineamientos_Acceso_PEMEX_Logistica_Escamela.pdf";

    /** QR con el token del visitante y su nombre debajo. Devuelve null si falla. */
    public static Bitmap generate(String token, String label) {
        try {
            int size = 800, extra = 120;
            Bitmap qr = new BarcodeEncoder().encodeBitmap(token, BarcodeFormat.QR_CODE, size, size);

            Bitmap out = Bitmap.createBitmap(size, size + extra, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(out);
            canvas.drawColor(Color.WHITE);
            canvas.drawBitmap(qr, 0, 0, null);

            TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(Color.BLACK);
            p.setTextSize(48);
            p.setFakeBoldText(true);
            p.setTextAlign(Paint.Align.CENTER);
            String text = TextUtils.ellipsize(label, p, size - 80, TextUtils.TruncateAt.END).toString();
            canvas.drawText(text, size / 2f, size + 75, p);
            return out;
        } catch (WriterException e) {
            return null;
        }
    }

    /**
     * Abre el menú de compartir con el QR y el PDF de lineamientos.
     * Devuelve true si se adjuntaron los dos; false si el PDF no está en assets
     * (en ese caso se comparte solo el QR).
     */
    public static boolean share(Context ctx, Bitmap bmp, String name) throws IOException {
        ArrayList<Uri> uris = new ArrayList<>();
        uris.add(saveQr(ctx, bmp, name));

        boolean pdfIncluded = true;
        try {
            uris.add(saveLineamientos(ctx));
        } catch (IOException e) {
            pdfIncluded = false;
        }

        Intent i = new Intent(pdfIncluded ? Intent.ACTION_SEND_MULTIPLE : Intent.ACTION_SEND);

        if (pdfIncluded) {
            i.setType("*/*");   // mezcla de imagen y PDF
            i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        } else {
            i.setType("image/png");
            i.putExtra(Intent.EXTRA_STREAM, uris.get(0));
        }

// ClipData asegura que la app destino reciba permiso de lectura sobre todos los archivos
        ClipData clip = ClipData.newRawUri("adjuntos", uris.get(0));
        for (int k = 1; k < uris.size(); k++) clip.addItem(new ClipData.Item(uris.get(k)));
        i.setClipData(clip);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

        ctx.startActivity(Intent.createChooser(i, "Compartir QR"));
        return pdfIncluded;
    }

    private static Uri saveQr(Context ctx, Bitmap bmp, String name) throws IOException {
        File f = new File(cacheDir(ctx), "qr_" + name.replaceAll("[^a-zA-Z0-9]", "_") + ".png");
        try (FileOutputStream os = new FileOutputStream(f)) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, os);
        }
        return FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".fileprovider", f);
    }

    /** Copia el PDF desde assets a caché (para poder adjuntarlo). */
    private static Uri saveLineamientos(Context ctx) throws IOException {
        File f = new File(cacheDir(ctx), LINEAMIENTOS_ASSET);
        try (InputStream in = ctx.getAssets().open(LINEAMIENTOS_ASSET);
             OutputStream out = new FileOutputStream(f)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
        return FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".fileprovider", f);
    }

    private static File cacheDir(Context ctx) {
        File dir = new File(ctx.getCacheDir(), "qr");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }
}