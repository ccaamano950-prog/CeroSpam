package cl.cerospam.app;

import android.content.Context;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

// ===== IDIOMAS: el texto en español es la clave; las traducciones están en assets/idiomas.tsv =====
final class Idioma {
    private Idioma() {}
    static final String[] CODIGOS = {"es", "en", "pt", "fr", "de", "it", "zh", "hi", "ar", "ru"};
    static final String[] NOMBRES = {"Español", "English", "Português", "Français", "Deutsch", "Italiano",
            "中文", "हिन्दी", "العربية", "Русский"};
    private static final String[] VOCES = {"es-CL", "en-US", "pt-BR", "fr-FR", "de-DE", "it-IT",
            "zh-CN", "hi-IN", "ar", "ru-RU"};
    private static final Map<String, String> TABLA = new HashMap<>();
    private static int actual;   // 0 = español

    // Países de cada idioma (código de país del número registrado, la red o el chip)
    private static final String[][] PAISES = {
            {"es", "CL AR MX CO PE VE EC BO PY UY CR PA GT HN SV NI CU DO PR ES GQ"},
            {"en", "US GB AU NZ IE ZA NG KE GH JM TT"},
            {"pt", "BR PT AO MZ CV GW ST"},
            {"fr", "FR SN CI ML BF NE CD CG GA HT MG MC"},
            {"de", "DE AT LI"},
            {"it", "IT SM"},
            {"zh", "CN TW HK MO"},
            {"hi", "IN"},
            {"ar", "SA EG AE IQ JO KW LB LY MA DZ TN SD SY YE OM QA BH PS"},
            {"ru", "RU BY KZ KG"}};

    private static String delPais(String iso) {
        for (String[] p : PAISES) if ((" " + p[1] + " ").contains(" " + iso + " ")) return p[0];
        return Locale.getDefault().getLanguage();   // país fuera de la lista: idioma del teléfono
    }

    /** El idioma elegido en Ajustes; en automático, el de tu país (inglés si no hay traducción). */
    static synchronized void cargar(Context c) {
        String codigo = Datos.prefs(c).getString("idioma", "");
        if (codigo.isEmpty()) codigo = delPais(Datos.pais(c));
        int nuevo = 1;
        for (int i = 0; i < CODIGOS.length; i++) if (CODIGOS[i].equals(codigo)) nuevo = i;
        if (nuevo == actual && (nuevo == 0 || !TABLA.isEmpty())) return;   // ya está cargado
        actual = nuevo;
        TABLA.clear();
        if (actual == 0) return;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(
                c.getAssets().open("idiomas.tsv"), StandardCharsets.UTF_8))) {
            for (String linea; (linea = r.readLine()) != null; ) {
                String[] f = linea.split("\t");
                if (f.length == CODIGOS.length) TABLA.put(f[0].replace("\\n", "\n"), f[actual].replace("\\n", "\n"));
            }
        } catch (IOException x) { actual = 0; TABLA.clear(); }
    }

    /** Traducción; si no hay, queda el texto original. */
    static synchronized String t(String es) {
        String v = TABLA.get(es);
        return v != null ? v : es;
    }

    static String t(String es, Object... datos) { return String.format(t(es), datos); }

    /** Los motivos se guardan en español; solo se traducen al mostrarlos. */
    static String motivo(String m) {
        return m.startsWith("Cobranza · ") ? t("Cobranza") + m.substring("Cobranza".length()) : t(m);
    }

    static Locale voz() { return Locale.forLanguageTag(VOCES[actual]); }

    static boolean derechaAIzquierda() { return CODIGOS[actual].equals("ar"); }
}
