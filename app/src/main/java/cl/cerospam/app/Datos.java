package cl.cerospam.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.telephony.TelephonyManager;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Todo se guarda dentro del teléfono: no hay base de datos ni Internet. */
final class Datos {
    private Datos() {}

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("cerospam", Context.MODE_PRIVATE);
    }

    static Set<String> prefijos(Context c) {
        Set<String> s = prefs(c).getStringSet("prefijos", null);
        return new TreeSet<>(s != null ? s : new LinkedHashSet<>(Arrays.asList(Reglas.DE_FABRICA)));
    }

    static void guardarPrefijos(Context c, Set<String> s) {
        prefs(c).edit().putStringSet("prefijos", new TreeSet<>(s)).apply();
    }

    private static final Map<String, String> CODIGOS = Map.of(
        "cl", "+56", "ar", "+54", "pe", "+51", "co", "+57", "mx", "+52",
        "br", "+55", "es", "+34", "fr", "+33", "in", "+91", "us", "+1");

    static String codigoPais(Context c) {
        TelephonyManager t = c.getSystemService(TelephonyManager.class);
        String iso = t == null ? "" : t.getNetworkCountryIso().toLowerCase(Locale.ROOT);
        return CODIGOS.getOrDefault(iso, "+56");
    }

    static synchronized void anotar(Context c, String que) {
        String linea = new SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(new Date()) + "  " + que;
        String[] antes = prefs(c).getString("historial", "").split("\n");
        StringBuilder todo = new StringBuilder(linea);
        for (int i = 0; i < antes.length && i < 49; i++) if (!antes[i].isEmpty()) todo.append('\n').append(antes[i]);
        prefs(c).edit().putString("historial", todo.toString()).apply();
    }
}
