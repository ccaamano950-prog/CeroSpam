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
import java.util.Set;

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

    /** Solo bloquea llamadas perdidas: si la cortaste tú, no cuenta. */
    private void revisar(Context c, long desde) {
        try (Cursor r = c.getContentResolver().query(CallLog.Calls.CONTENT_URI,
                new String[]{CallLog.Calls.NUMBER, CallLog.Calls.TYPE},
                CallLog.Calls.DATE + " >= ?", new String[]{String.valueOf(desde - 5000)}, CallLog.Calls.DATE + " DESC")) {
            if (r == null || !r.moveToFirst() || r.getInt(1) != CallLog.Calls.MISSED_TYPE) return;
            String numero = r.getString(0);
            if (numero == null || numero.isEmpty() || Aviso.contacto(c, numero) != null) return;
            Set<String> set = Datos.prefijos(c);
            set.add(Reglas.normalizar(numero, Datos.codigoPais(c)));
            Datos.guardarPrefijos(c, set);
            Datos.anotar(c, "Anti-bot: bloqueado " + numero);
        }
    }
}
