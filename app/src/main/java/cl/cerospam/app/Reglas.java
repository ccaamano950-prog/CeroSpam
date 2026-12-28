package cl.cerospam.app;

import java.util.Collection;
import java.util.Locale;
import java.util.regex.Pattern;

/** Decide qué es spam. No usa nada de Android, para poder probarlo aparte. */
public final class Reglas {
    private Reglas() {}

    // ===== PREFIJOS BLOQUEADOS DE FÁBRICA (código de país + prefijo) =====
    public static final String[] DE_FABRICA = {
        "+56600", "+56809",                     // Chile
        "+91140",                               // India
        "+55303",                               // Brasil (0303)
        "+33162", "+33163", "+33270", "+33271", "+33377", "+33378",   // Francia
        "+33424", "+33425", "+33568", "+33569", "+33948", "+33949",
    };

    /** Deja el número como +código... usando el país del teléfono si viene sin él. */
    public static String normalizar(String numero, String codigoPais) {
        if (numero == null) return "";
        String n = numero.replaceAll("[^0-9+]", "");
        if (n.startsWith("+")) return n;
        if (n.startsWith("00")) return "+" + n.substring(2);
        if (n.startsWith("0")) n = n.substring(1);
        return n.isEmpty() ? "" : codigoPais + n;
    }

    public static boolean coincide(String numero, String codigoPais, Collection<String> prefijos) {
        String n = normalizar(numero, codigoPais);
        for (String p : prefijos) if (n.startsWith(p)) return true;
        return false;
    }

    public static boolean esExtranjero(String numero, String codigoPais) {
        String n = normalizar(numero, codigoPais);
        return !n.isEmpty() && !n.startsWith(codigoPais);
    }

    // ===== ¿SE BLOQUEA? Lo que tú decides manda sobre las reglas =====
    public static boolean bloqueado(String numero, String codigoPais, boolean esContacto, boolean extranjeros,
            Collection<String> permitidos, Collection<String> reportados, Collection<String> prefijos) {
        String n = normalizar(numero, codigoPais);
        if (n.isEmpty() || permitidos.contains(n)) return false;       // desbloqueado por ti
        if (reportados.contains(n) || prefijos.contains(n)) return true; // reportado o bloqueado por ti
        if (esContacto) return false;
        return coincide(n, codigoPais, prefijos) || (extranjeros && esExtranjero(n, codigoPais));
    }

    /** Un remitente guardado en contactos aparece con su nombre, no como número. */
    public static boolean pareceNumero(String remitente) {
        return remitente != null && remitente.replaceAll("[\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]", "")
                .trim().matches("\\+?[0-9 ()-]{3,}");
    }

    private static final Pattern CLAVE = Pattern.compile("c[oó]digo|clave|contraseña|verificaci[oó]n|\\botp\\b|\\bpin\\b");
    private static final Pattern GANCHO = Pattern.compile(
        "ganaste|ganador|premio|sorteo|pr[eé]stamo|cr[eé]dito aprobado|oferta|descuento|casino|apuesta|bono|haz clic|ingresa aqu[ií]|bloquead|suspendid|paquete retenido");
    private static final Pattern ENLACE = Pattern.compile("https?://|www\\.|bit\\.ly|\\b[a-z0-9-]+\\.(com|net|xyz|top|info|link|click)\\b");

    /** SMS de un número desconocido con enlace y palabras de gancho. Nunca oculta códigos ni claves. */
    public static boolean textoSospechoso(String texto) {
        if (texto == null) return false;
        String t = texto.toLowerCase(Locale.ROOT);
        return !CLAVE.matcher(t).find() && GANCHO.matcher(t).find() && ENLACE.matcher(t).find();
    }
}
