package com.app.attendencerecord.helper;

import android.annotation.SuppressLint;
import android.content.Context;
import android.net.wifi.SoftApConfiguration;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import androidx.annotation.RequiresApi;

/**
 * Crea una zona Wi-Fi propia de la app ("local-only hotspot", Android 8+).
 * No da internet; solo sirve para que otros dispositivos se conecten al teléfono.
 * Android genera el nombre y la contraseña de la red, y se muestran en el QR de conexión.
 *
 * Permisos: ver el AndroidManifest (NEARBY_WIFI_DEVICES en Android 13+, ubicación en 8-12).
 */
@RequiresApi(Build.VERSION_CODES.O)
public class HotspotHelper {

    public interface Callback {
        void onStarted(String ssid, String password, boolean wpa3);
        void onFailed(String reason);
        /** El sistema detuvo la zona Wi-Fi por su cuenta (por ejemplo, el usuario apagó el Wi-Fi). */
        void onLost();
    }

    private final WifiManager wifi;
    private WifiManager.LocalOnlyHotspotReservation reservation;
    private boolean stopped;

    public HotspotHelper(Context ctx) {
        wifi = (WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
    }

    @SuppressLint("MissingPermission")   // el permiso se pide antes, en el fragmento
    public void start(final Callback cb) {
        try {
            wifi.startLocalOnlyHotspot(new WifiManager.LocalOnlyHotspotCallback() {
                @Override
                public void onStarted(WifiManager.LocalOnlyHotspotReservation r) {
                    if (stopped) { r.close(); return; }
                    reservation = r;
                    readCredentials(r, cb);
                }

                @Override
                public void onStopped() {
                    if (!stopped) cb.onLost();
                }

                @Override
                public void onFailed(int reason) {
                    cb.onFailed(reasonText(reason));
                }
            }, new Handler(Looper.getMainLooper()));
        } catch (SecurityException e) {
            cb.onFailed("Falta el permiso para crear la zona Wi-Fi.");
        } catch (IllegalStateException e) {
            cb.onFailed("Ya hay una zona Wi-Fi de la app activa.");
        }
    }

    public void stop() {
        stopped = true;
        if (reservation != null) {
            reservation.close();   // apaga la zona Wi-Fi
            reservation = null;
        }
    }

    @SuppressWarnings("deprecation")
    private void readCredentials(WifiManager.LocalOnlyHotspotReservation r, Callback cb) {
        String ssid;
        String pass;
        boolean wpa3 = false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            SoftApConfiguration c = r.getSoftApConfiguration();
            ssid = c.getSsid();
            pass = c.getPassphrase();
            wpa3 = c.getSecurityType() == SoftApConfiguration.SECURITY_TYPE_WPA3_SAE;
        } else {
            WifiConfiguration c = r.getWifiConfiguration();
            ssid = unquote(c.SSID);
            pass = unquote(c.preSharedKey);
        }
        cb.onStarted(ssid == null ? "" : ssid, pass == null ? "" : pass, wpa3);
    }

    private static String unquote(String s) {
        if (s != null && s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
            return s.substring(1, s.length() - 1);
        }
        return s;
    }

    private static String reasonText(int reason) {
        switch (reason) {
            case WifiManager.LocalOnlyHotspotCallback.ERROR_INCOMPATIBLE_MODE:
                return "Android no permite crearla ahora: probablemente ya tienes activa la zona Wi-Fi normal del teléfono.";
            case WifiManager.LocalOnlyHotspotCallback.ERROR_TETHERING_DISALLOWED:
                return "Este teléfono tiene bloqueada la zona Wi-Fi.";
            case WifiManager.LocalOnlyHotspotCallback.ERROR_NO_CHANNEL:
                return "No hay un canal Wi-Fi disponible.";
            default:
                return "No se pudo crear. En Android 8 a 12 verifica que la ubicación del teléfono esté activada.";
        }
    }
}