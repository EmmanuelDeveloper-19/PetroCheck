package com.app.attendencerecord.util;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Locale;

/** Utilidades de red en Java puro (sin APIs de Android). */
public class NetUtil {

    /**
     * IPv4 privada de la mejor interfaz Wi-Fi / zona Wi-Fi del teléfono, o null si no hay.
     * Prefiere la interfaz de la zona Wi-Fi (ap0, swlan0, wlan1...) sobre la del Wi-Fi cliente (wlan0)
     * y descarta datos móviles (rmnet...), VPN (tun...) y similares.
     */

    public static String findLocalIp() {

        String best = null;
        int bestScore = 0;

        try {
            Enumeration<NetworkInterface> interfaces =
                    NetworkInterface.getNetworkInterfaces();

            while (interfaces != null && interfaces.hasMoreElements()) {

                NetworkInterface ni = interfaces.nextElement();

                if (!ni.isUp() || ni.isLoopback()) continue;

                String name = ni.getName();

                for (InetAddress address :
                        Collections.list(ni.getInetAddresses())) {

                    if (!(address instanceof Inet4Address)) continue;
                    if (!address.isSiteLocalAddress()) continue;

                    String ip = address.getHostAddress();
                    int score = score(name);

                    android.util.Log.d(
                            "HOTSPOT_NETWORK",
                            "Interfaz: " + name +
                                    " | IP: " + ip +
                                    " | Score: " + score
                    );

                    if (score > bestScore) {
                        best = ip;
                        bestScore = score;
                    }
                }
            }

        } catch (Exception e) {
            android.util.Log.e(
                    "HOTSPOT_NETWORK",
                    "Error buscando IP",
                    e
            );
        }

        android.util.Log.d(
                "HOTSPOT_NETWORK",
                "IP SELECCIONADA: " + best
        );

        return best;
    }

    static int score(String name) {
        String n = name.toLowerCase(Locale.US);
        if (n.startsWith("ap") || n.startsWith("softap") || n.startsWith("swlan")) return 4;  // zona Wi-Fi
        if (n.matches("wlan[1-9].*")) return 3;                                               // segunda interfaz = AP
        if (n.startsWith("wlan")) return 2;                                                   // Wi-Fi cliente
        if (n.startsWith("rndis") || n.startsWith("eth")) return 1;                           // USB / cable
        return 0;
    }

    public static String url(String ip, int port, String path) {
        return "http://" + ip + ":" + port + path;
    }

    /** Texto estándar de QR para unirse a una red Wi-Fi (lo reconocen la cámara de Android y de iPhone). */
    public static String wifiQr(String ssid, String password, boolean wpa3) {
        boolean open = password == null || password.isEmpty();
        StringBuilder sb = new StringBuilder("WIFI:");
        sb.append("T:").append(open ? "nopass" : (wpa3 ? "SAE" : "WPA")).append(';');
        sb.append("S:").append(escape(ssid)).append(';');
        if (!open) sb.append("P:").append(escape(password)).append(';');
        sb.append(';');
        return sb.toString();
    }

    static String escape(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' || c == ';' || c == ',' || c == ':' || c == '"') sb.append('\\');
            sb.append(c);
        }
        return sb.toString();
    }


    public static void printNetworkInterfaces() {

        try {
            Enumeration<NetworkInterface> interfaces =
                    NetworkInterface.getNetworkInterfaces();

            android.util.Log.d("NETWORK_DIAG", "===== REDES DEL DISPOSITIVO =====");

            while (interfaces != null && interfaces.hasMoreElements()) {

                NetworkInterface ni = interfaces.nextElement();

                android.util.Log.d(
                        "NETWORK_DIAG",
                        "INTERFAZ: " + ni.getName() +
                                " | UP: " + ni.isUp() +
                                " | LOOPBACK: " + ni.isLoopback()
                );

                for (InetAddress address :
                        Collections.list(ni.getInetAddresses())) {

                    android.util.Log.d(
                            "NETWORK_DIAG",
                            "   IP: " + address.getHostAddress() +
                                    " | IPv4: " + (address instanceof Inet4Address) +
                                    " | LOCAL: " + address.isSiteLocalAddress()
                    );
                }
            }

        } catch (Exception e) {
            android.util.Log.e("NETWORK_DIAG", "Error", e);
        }
    }

}