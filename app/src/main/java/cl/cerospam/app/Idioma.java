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

    /** El idioma elegido en Ajustes; en automático, el del teléfono (inglés si no está en la lista). */
    static synchronized void cargar(Context c) {
        String codigo = Datos.prefs(c).getString("idioma", "");
        if (codigo.isEmpty()) codigo = Locale.getDefault().getLanguage();
        int nuevo = 1;
        for (int i = 0; i < CODIGOS.length; i++) if (CODIGOS[i].equals(codigo)) nuevo = i;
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
