package cl.cerospam.app;

import android.content.Context;
import java.io.IOException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.json.JSONException;
import org.json.JSONObject;

// ===== CÓDIGO DE REGALO: 3 meses sin anuncios, un solo uso =====
final class Regalo {
    private Regalo() {}
    private static final long DIAS = 90;

    static boolean premium(Context c) {
        return System.currentTimeMillis() < Datos.prefs(c).getLong("premium_hasta", 0);
    }

    /** Llamar fuera del hilo principal. Si ya lo usé yo (p. ej. reinstalé), recupera el tiempo que queda. */
    static void activar(Context c, String codigo) throws IOException {
        Nube.Sesion yo = Nube.sesion(c);
        String url = Nube.RAIZ + "codigos/" + codigo;
        JSONObject f = Nube.leerDocumento(url, yo.token);
        if (f == null) throw new IOException("Ese código no existe");
        // Código maestro: solo existe en la base de datos (nunca en la app), se reutiliza y no vence
        if ("true".equals(texto(f, "maestro", "booleanValue"))) {
            Datos.prefs(c).edit().putLong("premium_hasta", Long.MAX_VALUE).apply();
            return;
        }
        String usadoPor = texto(f, "usadoPor", "stringValue");
        Instant desde = Instant.now();
        try {
            if (usadoPor.isEmpty()) {
                Nube.escribirSolo(url, yo.token, new JSONObject()
                        .put("usadoPor", new JSONObject().put("stringValue", yo.uid))
                        .put("usadoEn", new JSONObject().put("timestampValue", desde.toString())));
            } else if (usadoPor.equals(yo.uid)) desde = Instant.parse(texto(f, "usadoEn", "timestampValue"));
            else throw new IOException("Ese código ya fue usado");
        } catch (JSONException x) { throw new IOException("No se pudo activar"); }
        long hasta = desde.plus(DIAS, ChronoUnit.DAYS).toEpochMilli();
        if (hasta < System.currentTimeMillis()) throw new IOException("Ese código ya venció");
        Datos.prefs(c).edit().putLong("premium_hasta", hasta).apply();
    }

    private static String texto(JSONObject campos, String clave, String tipo) {
        JSONObject v = campos.optJSONObject(clave);
        return v == null ? "" : v.optString(tipo, "");
    }
}
