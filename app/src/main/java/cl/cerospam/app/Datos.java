package cl.cerospam.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.telephony.TelephonyManager;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/** Ajustes y bloqueos se guardan dentro del teléfono. */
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

    // ===== REPORTAR, BLOQUEAR Y DESBLOQUEAR =====
    private static Set<String> conjunto(Context c, String clave) {
        return new TreeSet<>(prefs(c).getStringSet(clave, new TreeSet<>()));
    }

    private static String norma(Context c, String numero) {
        return Reglas.normalizar(numero, codigoPais(c));
    }

    // ===== NÚMEROS DE EE. UU. Y CANADÁ (+1) QUE VIENEN CON LA APP =====
    private static Set<String> incluidos;

    private static synchronized Set<String> incluidos(Context c) {
        if (incluidos != null) return incluidos;
        Set<String> s = new HashSet<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(
                c.getAssets().open("bloqueados_us.txt"), StandardCharsets.UTF_8))) {
            for (String l = r.readLine(); l != null; l = r.readLine())
                if (!l.trim().isEmpty()) s.add(l.trim());
        } catch (IOException x) { return s; }   // si falla, se reintenta en la próxima llamada
        incluidos = s;
        return s;
    }

    /** Motivo con que reportaste el número, o null si no lo reportaste. */
    static String motivo(Context c, String numero) {
        return prefs(c).getString("motivo_" + norma(c, numero), null);
    }

    static Set<String> reportados(Context c) {
        return conjunto(c, "reportados");
    }

    static boolean bloqueado(Context c, String numero, boolean esContacto) {
        if (Aviso.emergencia(c, numero) != null) return false;   // emergencias: nunca son spam
        if (!permitido(c, numero) && conjunto(c, "automaticos").contains(norma(c, numero))) return true;
        if (!esContacto && !permitido(c, numero)
                && (Comunidad.numeros(c).contains(norma(c, numero)) || incluidos(c).contains(norma(c, numero)))) return true;
        return Reglas.bloqueado(numero, codigoPais(c), esContacto, prefs(c).getBoolean("extranjeros", false),
                conjunto(c, "permitidos"), reportados(c), prefijos(c));
    }

    /** Lo que bloqueaste tú (sin los prefijos que vienen de fábrica). */
    static Set<String> propios(Context c) {
        Set<String> s = prefijos(c);
        s.removeAll(Arrays.asList(Reglas.DE_FABRICA));
        return s;
    }

    /** Spam bloqueado solo por reglas automáticas: se bloquea pero no se muestra. */
    static boolean oculto(Context c, String numero, boolean esContacto) {
        String n = norma(c, numero);
        if (!bloqueado(c, numero, esContacto) || propios(c).contains(n) || reportados(c).contains(n)) return false;
        return conjunto(c, "automaticos").contains(n) || Comunidad.numeros(c).contains(n) || incluidos(c).contains(n)
                || Reglas.coincide(n, codigoPais(c), Arrays.asList(Reglas.DE_FABRICA));
    }

    /** Remitente de SMS que no es un celular del país: se bloquea en este teléfono, sin preguntar. */
    static void bloquearAutomatico(Context c, String numero) {
        String n = norma(c, numero);
        Set<String> a = conjunto(c, "automaticos"), si = conjunto(c, "permitidos");
        a.add(n);
        si.remove(n);
        prefs(c).edit().putStringSet("automaticos", a).putStringSet("permitidos", si).apply();
        anotar(c, "Bloqueado automáticamente " + n);
        cambio(c);
    }

    /** Hay bloqueos nuevos que respaldar en la cuenta. */
    private static void cambio(Context c) {
        prefs(c).edit().putBoolean("bloqueos_sucios", true).apply();
        Comunidad.enSegundoPlano(c);
    }

    static boolean permitido(Context c, String numero) {
        return conjunto(c, "permitidos").contains(norma(c, numero));
    }

    static void bloquear(Context c, String numero) {
        bloquearSoloAqui(c, numero);
        Comunidad.anotar(c, norma(c, numero));
        Comunidad.enSegundoPlano(c);
    }

    static void bloquearSoloAqui(Context c, String numero) {
        String n = norma(c, numero);
        Set<String> set = prefijos(c), si = conjunto(c, "permitidos");
        set.add(n);
        si.remove(n);
        guardarPrefijos(c, set);
        prefs(c).edit().putStringSet("permitidos", si).apply();
        anotar(c, "Bloqueaste " + n);
        cambio(c);
    }

    /** Tu reporte bloquea el número de forma permanente (hasta que tú lo desbloquees). */
    static void reportar(Context c, String numero, String motivo) {
        bloquear(c, numero);
        String n = norma(c, numero);
        Set<String> r = reportados(c);
        r.add(n);
        prefs(c).edit().putStringSet("reportados", r).putString("motivo_" + n, motivo).apply();
        anotar(c, "Reportaste " + n + " (" + motivo + ")");
        cambio(c);
    }

    static void desbloquear(Context c, String numero) {
        String n = norma(c, numero);
        Set<String> set = prefijos(c), r = reportados(c), si = conjunto(c, "permitidos");
        set.remove(n);
        r.remove(n);
        si.add(n);
        guardarPrefijos(c, set);
        Set<String> a = conjunto(c, "automaticos");
        a.remove(n);
        prefs(c).edit().putStringSet("reportados", r).putStringSet("permitidos", si).putStringSet("automaticos", a)
                .remove("motivo_" + n).apply();
        cambio(c);
        anotar(c, "Desbloqueaste " + n);
        Comunidad.retirar(c, n);
    }

    /** País elegido por la persona; si no eligió, el de la red, el chip o el idioma del teléfono. */
    static String pais(Context c) {
        String elegido = prefs(c).getString("pais", "");
        if (Paises.codigo(elegido) != null && !elegido.isEmpty()) return elegido;
        TelephonyManager t = c.getSystemService(TelephonyManager.class);
        String[] posibles = {t == null ? "" : t.getNetworkCountryIso(), t == null ? "" : t.getSimCountryIso(),
                Locale.getDefault().getCountry()};
        for (String iso : posibles)
            if (iso != null && iso.length() == 2 && Paises.codigo(iso) != null) return iso.toUpperCase(Locale.ROOT);
        return "CL";
    }

    static String codigoPais(Context c) {
        return Paises.codigo(pais(c));
    }

    static synchronized void anotar(Context c, String que) {
        String linea = new SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(new Date()) + "  " + que;
        String[] antes = prefs(c).getString("historial", "").split("\n");
        StringBuilder todo = new StringBuilder(linea);
        for (int i = 0; i < antes.length && i < 49; i++) if (!antes[i].isEmpty()) todo.append('\n').append(antes[i]);
        prefs(c).edit().putString("historial", todo.toString()).apply();
    }
}
