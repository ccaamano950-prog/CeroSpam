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
        if (n.lastIndexOf('+') > 0) n = n.substring(n.lastIndexOf('+'));   // nunca dos prefijos: vale el último
        if (n.startsWith("+")) return n;
        if (codigoPais.equals("+56") && n.matches("569[0-9]{8}")) return "+" + n;   // Chile escrito sin el +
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

    /** Números inventados: termina en 8 cifras iguales (00000000, 11111111...) o en una escalera. */
    public static boolean numeroFalso(String numero) {
        String n = numero.replaceAll("[^0-9]", "");
        return n.matches("[0-9]*([0-9])\\1{7}") || n.endsWith("12345678") || n.endsWith("87654321");
    }

    // ===== ¿SE BLOQUEA? Lo que tú decides manda sobre las reglas =====
    public static boolean bloqueado(String numero, String codigoPais, boolean esContacto, boolean extranjeros,
            Collection<String> permitidos, Collection<String> reportados, Collection<String> prefijos) {
        String n = normalizar(numero, codigoPais);
        if (n.isEmpty() || permitidos.contains(n)) return false;       // desbloqueado por ti
        if (reportados.contains(n) || prefijos.contains(n)) return true; // reportado o bloqueado por ti
        if (esContacto) return false;
        if (numeroFalso(n)) return true;
        return coincide(n, codigoPais, prefijos) || (extranjeros && esExtranjero(n, codigoPais));
    }

    /** El prefijo del campo de registro queda fijo: nunca se pierde el + ni se duplica el código. */
    public static String fijarPrefijo(String antes, String ahora, String codigoPais) {
        String n = ahora.replaceAll("[^0-9+]", "");
        if (n.lastIndexOf('+') > 0) return n.substring(n.lastIndexOf('+'));
        if (n.startsWith("+")) return n;
        if (n.isEmpty()) return codigoPais;
        if (antes.equals("+" + n)) return antes;   // solo se intentó borrar el +
        return codigoPais + n;
    }

    /** SMS: solo se aceptan números de tu país (en Chile, celulares +569). Los nombres de remitente no se juzgan aquí. */
    public static boolean remitenteSpam(String remitente, String codigoPais) {
        if (!pareceNumero(remitente)) return false;
        String n = normalizar(remitente, codigoPais);
        if (codigoPais.equals("+56")) return !n.matches("\\+569[0-9]{8}");
        return !n.startsWith(codigoPais) || n.length() < codigoPais.length() + 8;
    }

    /** Un remitente guardado en contactos aparece con su nombre, no como número. */
    public static boolean pareceNumero(String remitente) {
        return remitente != null && remitente.replaceAll("[\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]", "")
                .trim().matches("\\+?[0-9 ()-]{3,}");
    }

    private static final Pattern CLAVE = Pattern.compile("c[oó]digo|clave|contraseña|verificaci[oó]n|\\botp\\b|\\bpin\\b");
    private static final Pattern GANCHO = Pattern.compile(
        "ganaste|ganador|premio|acreditaron|acreditad|tu saldo|reactiva|canjea|sorteo|pr[eé]stamo|cr[eé]dito aprobado|oferta|descuento|casino|apuesta|bono|haz clic|ingresa aqu[ií]|bloquead|suspendid|paquete retenido");
    private static final Pattern ENLACE = Pattern.compile("https?://|www\\.|bit\\.ly|\\b[a-z0-9-]+\\.(com|net|xyz|top|info|link|click)\\b");

    /** Mensajes con códigos o claves: nunca se bloquea a quien los envía. */
    public static boolean traeClave(String texto) {
        return texto != null && CLAVE.matcher(texto.toLowerCase(Locale.ROOT)).find();
    }

    /** SMS de un número desconocido con enlace y palabras de gancho. Nunca oculta códigos ni claves. */
    public static boolean textoSospechoso(String texto) {
        if (texto == null) return false;
        String t = texto.toLowerCase(Locale.ROOT);
        return !CLAVE.matcher(t).find() && GANCHO.matcher(t).find() && ENLACE.matcher(t).find();
    }

    // Nombres que nadie puede usar al registrarse (para que no se hagan pasar por bancos u organismos)
    private static final String[] PALABRAS = {"bank", "bci", "bice", "itau", "sbi", "hdfc", "sii", "pdi", "afp",
            "wom", "claro", "entel", "visa", "ripley", "security"};
    private static final String[] TROZOS = {"banco", "santander", "scotiabank", "falabella", "bbva", "mastercard",
            "carabineros", "policia", "tesoreria", "fonasa", "isapre", "municipalidad", "ministerio", "gobierno",
            "servipag", "chileatiende", "movistar", "soporte", "seguridad"};
    private static final String[] JUNTOS = {"bankofamerica", "mercadopago", "registrocivil", "correoschile", "bancoestado"};

    public static boolean nombreProhibido(String nombre) {
        String n = java.text.Normalizer.normalize(nombre.toLowerCase(java.util.Locale.ROOT), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").replace('0', 'o').replace('1', 'i').replace('3', 'e')
                .replace('4', 'a').replace('5', 's').replace('@', 'a').replace('$', 's');
        String[] palabras = n.split("[^a-z0-9]+");
        String junto = String.join("", palabras);
        for (String t : JUNTOS) if (junto.contains(t)) return true;
        boolean separado = true;   // "B a n c o"
        for (String p : palabras) if (p.length() > 1) separado = false;
        for (String p : palabras) {
            for (String t : PALABRAS) if (p.equals(t)) return true;
            for (String t : TROZOS) if (p.contains(t)) return true;
        }
        if (separado) for (String t : TROZOS) if (junto.contains(t)) return true;
        return false;
    }
}
