package cl.cerospam.app;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.os.Handler;
import android.os.Looper;
import android.provider.CallLog;
import android.telephony.TelephonyManager;

/** Sigue el estado de la llamada: quita el aviso y detecta llamadas "anti-bot". */
public class Telefono extends BroadcastReceiver {
    private static final long CORTA = 3000;   // sonó 3 segundos o menos y cortaron

    @Override
    public void onReceive(Context c, Intent i) {
        if (!TelephonyManager.ACTION_PHONE_STATE_CHANGED.equals(i.getAction())) return;
        String estado = i.getStringExtra(TelephonyManager.EXTRA_STATE);
        SharedPreferences p = Datos.prefs(c);
        if (TelephonyManager.EXTRA_STATE_RINGING.equals(estado)) {
            if (p.getLong("sonando", 0) == 0) p.edit().putLong("sonando", System.currentTimeMillis()).apply();
            return;
        }
        Aviso.quitar(c);
        if (TelephonyManager.EXTRA_STATE_IDLE.equals(estado) && Familia.compartoCon(c) != null) compartirConFamilia(c);
        long desde = p.getLong("sonando", 0);
        p.edit().remove("sonando").apply();
        if (!TelephonyManager.EXTRA_STATE_IDLE.equals(estado) || desde == 0 || !p.getBoolean("antibot", true)
                || System.currentTimeMillis() - desde > CORTA
                || c.checkSelfPermission(Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) return;
        PendingResult pendiente = goAsync();   // el registro de llamadas tarda un momento en escribirse
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            try { revisar(c, desde); } finally { pendiente.finish(); }
        }, 1500);
    }

    private void compartirConFamilia(Context c) {
        Context app = c.getApplicationContext();
        Familia.mostrarAviso(app);
        new Thread(() -> {
            try {
                Thread.sleep(2000);   // el registro tarda un momento en escribirse
                Familia.compartir(app);
            } catch (Exception x) { /* se vuelve a intentar al abrir la app */ }
        }).start();
    }

    /** Solo bloquea llamadas perdidas: si la cortaste tú, no cuenta. */
    private void revisar(Context c, long desde) {
        try (Cursor r = c.getContentResolver().query(CallLog.Calls.CONTENT_URI,
                new String[]{CallLog.Calls.NUMBER, CallLog.Calls.TYPE},
                CallLog.Calls.DATE + " >= ?", new String[]{String.valueOf(desde - 5000)}, CallLog.Calls.DATE + " DESC")) {
            if (r == null || !r.moveToFirst() || r.getInt(1) != CallLog.Calls.MISSED_TYPE) return;
            String numero = r.getString(0);
            if (numero == null || numero.isEmpty() || Aviso.contacto(c, numero) != null) return;
            if (Datos.permitido(c, numero)) return;   // si lo desbloqueaste, no se vuelve a bloquear
            Datos.bloquearSoloAqui(c, numero);
            Datos.anotar(c, "Anti-bot: bloqueado " + numero);
        }
    }
}
