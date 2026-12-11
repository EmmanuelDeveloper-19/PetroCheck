package com.app.attendencerecord.util;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;


public class LocalFileServer {

    public interface Listener {
        /** Se llama desde un hilo del servidor cada vez que una descarga termina completa. */
        void onDownload(int totalDownloads);
    }

    private static final String DOCX =
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    private static final int PREFERRED_PORT = 8080;

    private final File file;
    private final String safeName;
    private final String path;
    private final Listener listener;
    private final AtomicInteger downloads = new AtomicInteger();

    private volatile boolean running;
    private ServerSocket serverSocket;
    private ExecutorService pool;

    public LocalFileServer(File file, Listener listener) {
        this.file = file;
        this.listener = listener;
        this.safeName = file.getName().replaceAll("[^A-Za-z0-9._-]", "_");
        this.path = "/" + newToken() + "/" + safeName;
    }

    /** Ruta secreta que va en el QR (por ejemplo "/9f3a.../bitacora_caseta_2026-12-10.docx"). */
    public String getPath() { return path; }

    public int getDownloads() { return downloads.get(); }

    /** Inicia el servidor y devuelve el puerto en el que quedó escuchando. */
    public synchronized int start() throws IOException {
        if (running) return serverSocket.getLocalPort();
        try {
            serverSocket = new ServerSocket(PREFERRED_PORT);
        } catch (IOException busy) {
            serverSocket = new ServerSocket(0);   // cualquier puerto libre
        }
        running = true;
        pool = Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "report-server-worker");
            t.setDaemon(true);
            return t;
        });
        Thread acceptor = new Thread(this::acceptLoop, "report-server-accept");
        acceptor.setDaemon(true);
        acceptor.start();
        return serverSocket.getLocalPort();
    }

    public synchronized void stop() {
        running = false;
        try {
            if (serverSocket != null) serverSocket.close();
        } catch (IOException ignored) { }
        if (pool != null) pool.shutdownNow();
    }

    // ------------------------------------------------------------------ interno

    private void acceptLoop() {
        while (running) {
            try {
                Socket s = serverSocket.accept();
                pool.execute(() -> handle(s));
            } catch (RejectedExecutionException e) {
                return;
            } catch (IOException e) {
                if (!running) return;
                try { Thread.sleep(50); } catch (InterruptedException ie) { return; }
            }
        }
    }

    private void handle(Socket s) {
        try {
            s.setSoTimeout(10_000);
            InputStream in = new BufferedInputStream(s.getInputStream());
            String requestLine = readLine(in);
            if (requestLine == null || requestLine.isEmpty()) return;

            // Se leen (y se ignoran) las cabeceras hasta la línea vacía, con un tope
            for (int i = 0; i < 100; i++) {
                String h = readLine(in);
                if (h == null || h.isEmpty()) break;
            }

            OutputStream out = new BufferedOutputStream(s.getOutputStream());
            String[] parts = requestLine.split(" ");
            if (parts.length < 2) {
                sendText(out, 400, "Bad Request", "Solicitud no valida");
                return;
            }
            String method = parts[0];
            String target = parts[1];
            int q = target.indexOf('?');
            if (q >= 0) target = target.substring(0, q);

            if (!method.equals("GET") && !method.equals("HEAD")) {
                sendText(out, 405, "Method Not Allowed", "Metodo no permitido");
            } else if (!sameBytes(target, path) || !file.exists()) {
                sendText(out, 404, "Not Found", "No encontrado");
            } else {
                sendFile(out, method.equals("GET"));
            }
        } catch (IOException ignored) {
            // el cliente cerró la conexión o tardó demasiado: se descarta
        } finally {
            try { s.close(); } catch (IOException ignored) { }
        }
    }

    private void sendFile(OutputStream out, boolean withBody) throws IOException {
        String headers = "HTTP/1.1 200 OK\r\n"
                + "Content-Type: " + DOCX + "\r\n"
                + "Content-Length: " + file.length() + "\r\n"
                + "Content-Disposition: attachment; filename=\"" + safeName + "\"\r\n"
                + "Cache-Control: no-store\r\n"
                + "Connection: close\r\n\r\n";
        out.write(headers.getBytes(StandardCharsets.ISO_8859_1));

        if (withBody) {
            try (InputStream fin = new FileInputStream(file)) {
                byte[] buf = new byte[16 * 1024];
                int n;
                while ((n = fin.read(buf)) > 0) out.write(buf, 0, n);
            }
        }
        out.flush();

        // Solo cuenta si se envió completo (si el cliente cortó, arriba salta IOException)
        if (withBody && listener != null) listener.onDownload(downloads.incrementAndGet());
    }

    private void sendText(OutputStream out, int code, String reason, String body) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        String headers = "HTTP/1.1 " + code + " " + reason + "\r\n"
                + "Content-Type: text/plain; charset=utf-8\r\n"
                + "Content-Length: " + b.length + "\r\n"
                + "Connection: close\r\n\r\n";
        out.write(headers.getBytes(StandardCharsets.ISO_8859_1));
        out.write(b);
        out.flush();
    }

    private static String readLine(InputStream in) throws IOException {
        StringBuilder sb = new StringBuilder();
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\n') break;
            if (c != '\r') sb.append((char) c);
            if (sb.length() > 8192) throw new IOException("linea demasiado larga");
        }
        return (c == -1 && sb.length() == 0) ? null : sb.toString();
    }

    private static boolean sameBytes(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    private static String newToken() {
        byte[] raw = new byte[16];
        new SecureRandom().nextBytes(raw);
        StringBuilder sb = new StringBuilder(32);
        for (byte b : raw) sb.append(String.format("%02x", b));
        return sb.toString();
    }
}