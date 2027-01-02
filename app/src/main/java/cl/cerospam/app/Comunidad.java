package cl.cerospam.app;

import android.content.Context;
import java.io.IOException;
import java.net.URLEncoder;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

// ===== LISTA COMÚN EN EL SERVIDOR: con 3 personas distintas, el número queda bloqueado para todos =====
final class Comunidad {
    private Comunidad() {}
    private static final int NECESARIOS = 3;
    private static final long CADA = 3 * 60 * 60 * 1000L;

    // Estado del número propio
    static final int LIMPIO = 0, MARCADO = 1, ADVERTIDO = 2, DE_POR_VIDA = 3;

    private static long entero(JSONObject campos, String clave) {
        JSONObject v = campos.optJSONObject(clave);
        return v == null ? 0 : v.optLong("integerValue", 0);
    }

    /** Tras la advertencia, 3 personas nuevas que lo reporten lo bloquean de por vida. */
    private static int estado(long total, JSONObject apelacion) {
        if (apelacion == null) return total >= NECESARIOS ? MARCADO : LIMPIO;
        return total - entero(apelacion, "base") >= NECESARIOS ? DE_POR_VIDA : ADVERTIDO;
    }

    private static int estadoDe(Nube.Sesion yo, String numero) throws IOException {
        String n = URLEncoder.encode(numero, "UTF-8");
        JSONObject r = Nube.leerDocumento(Nube.RAIZ + "reportes/" + n, yo.token);
        return estado(r == null ? 0 : entero(r, "total"), Nube.leerDocumento(Nube.RAIZ + "apelaciones/" + n, yo.token));
    }

    private static String miNumero(Context c) {
        return Reglas.normalizar(Datos.prefs(c).getString("numero", ""), Datos.codigoPais(c));
    }

    /** Revisa mi número y los que esta cuenta ya apeló (así no sirve cambiar de número). */
    static int miEstado(Context c) throws IOException {
        Nube.Sesion yo = Nube.sesion(c);
        String mio = miNumero(c);
        int peor = mio.matches("\\+[0-9]{9,15}") ? estadoDe(yo, mio) : LIMPIO;
        try {
            JSONArray r = Nube.consultar(yo.token, new JSONObject().put("structuredQuery", new JSONObject()
                    .put("from", new JSONArray().put(new JSONObject().put("collectionId", "apelaciones")))
                    .put("where", new JSONObject().put("fieldFilter", new JSONObject()
                            .put("field", new JSONObject().put("fieldPath", "uid")).put("op", "EQUAL")
                            .put("value", new JSONObject().put("stringValue", yo.uid))))));
            for (int i = 0; i < r.length(); i++) {
                JSONObject d = r.getJSONObject(i).optJSONObject("document");
                if (d == null) continue;
                String numero = d.getString("name").substring(d.getString("name").lastIndexOf('/') + 1);
                if (estadoDe(yo, numero) == DE_POR_VIDA) return DE_POR_VIDA;
            }
        } catch (JSONException x) { throw new IOException("Respuesta no válida"); }
        return peor;
    }

    /** Segunda oportunidad: una sola vez por número, con explicación y advertencia aceptada. */
    static void apelar(Context c, String explicacion) throws IOException {
        Nube.Sesion yo = Nube.sesion(c);
        String n = URLEncoder.encode(miNumero(c), "UTF-8");
        JSONObject r = Nube.leerDocumento(Nube.RAIZ + "reportes/" + n, yo.token);
        if (r == null) return;
        try {
            Nube.escribir(Nube.RAIZ + "apelaciones/" + n, yo.token, new JSONObject()
                    .put("uid", new JSONObject().put("stringValue", yo.uid))
                    .put("base", new JSONObject().put("integerValue", Long.toString(entero(r, "total")))));
            Nube.escribir(Nube.RAIZ + "apelaciones/" + n + "/detalle/" + yo.uid, yo.token, new JSONObject()
                    .put("explicacion", new JSONObject().put("stringValue", explicacion)));
        } catch (JSONException x) { throw new IOException("No se pudo registrar"); }
        Datos.prefs(c).edit().remove("comunidad_fecha").apply();
    }

    static Set<String> numeros(Context c) {
        return Datos.prefs(c).getStringSet("comunidad", new HashSet<>());
    }

    /** Anota el número para enviarlo. Los contactos y los prefijos cortos nunca se envían. */
    static synchronized void anotar(Context c, String numero) {
        if (!numero.matches("\\+[0-9]{8,15}") || Aviso.contacto(c, numero) != null) return;
        Set<String> s = new HashSet<>(Datos.prefs(c).getStringSet("por_enviar", new HashSet<>()));
        s.add(numero);
        Datos.prefs(c).edit().putStringSet("por_enviar", s).putString("dia_" + numero, Resumen.dia(0)).apply();
    }

    private static synchronized void enviado(Context c, String numero) {
        Set<String> s = new HashSet<>(Datos.prefs(c).getStringSet("por_enviar", new HashSet<>()));
        s.remove(numero);
        Datos.prefs(c).edit().putStringSet("por_enviar", s).apply();
    }

    private static final Object TURNO = new Object();   // una sincronización a la vez, sin trabar la pantalla

    /** Envía mis reportes, respalda mis bloqueos y baja la lista común. Requiere cuenta; fuera del hilo principal. */
    static void sincronizar(Context c) throws IOException {
        if (Nube.correo(c) == null) return;
        synchronized (TURNO) {
            Set<String> pendientes = new HashSet<>(Datos.prefs(c).getStringSet("por_enviar", new HashSet<>()));
            boolean toca = System.currentTimeMillis() - Datos.prefs(c).getLong("comunidad_fecha", 0) > CADA
                    || !Datos.prefs(c).contains("bd_reportados") || !pendientes.isEmpty();
            boolean sucio = Datos.prefs(c).getBoolean("bloqueos_sucios", false)
                    || !Datos.prefs(c).getBoolean("fb_restaurado", false);
            if (pendientes.isEmpty() && !toca && !sucio) return;
            Nube.Sesion yo = Nube.sesion(c);
            try {
                boolean jefe = esModerador(c, yo);
                for (String n : pendientes) {
                    cambiar(yo, n);
                    Resumen.enviar(c, yo, n);
                    if (jefe) Nube.escribir(fijo(n), yo.token, new JSONObject()
                            .put("uid", new JSONObject().put("stringValue", yo.uid)));
                    enviado(c, n);
                }
                if (toca) bajar(c, yo);
                if (sucio) respaldarBloqueos(c, yo);
            } catch (JSONException x) { throw new IOException("Respuesta no válida"); }
        }
    }

    // ===== MODERADOR: su reporte bloquea para todos sin esperar a 3 =====
    // Se nombra en la consola de Firebase (colección "moderadores", con el correo como ID). La app no puede crearlo.
    static boolean moderador(Context c) {
        return Datos.prefs(c).getBoolean("moderador", false);
    }

    private static boolean esModerador(Context c, Nube.Sesion yo) {
        boolean si;
        try {
            String correo = Nube.correo(c).toLowerCase(java.util.Locale.ROOT);
            si = Nube.leerDocumento(Nube.RAIZ + "moderadores/" + URLEncoder.encode(correo, "UTF-8"), yo.token) != null;
        } catch (IOException x) { return false; }   // sin reglas nuevas o sin conexión
        Datos.prefs(c).edit().putBoolean("moderador", si).apply();
        return si;
    }

    private static String fijo(String numero) throws IOException {
        return Nube.RAIZ + "fijos/" + URLEncoder.encode(numero, "UTF-8");
    }

    // ===== MIS BLOQUEOS SE GUARDAN EN MI CUENTA (así vuelven al reinstalar) =====
    private static void respaldarBloqueos(Context c, Nube.Sesion yo) throws IOException, JSONException {
        String url = Nube.RAIZ + "usuarios/" + yo.uid + "/datos/bloqueos";
        Datos.prefs(c).edit().putBoolean("bloqueos_sucios", false).apply();
        try {
            if (!Datos.prefs(c).getBoolean("fb_restaurado", false)) {
                JSONObject doc = Nube.leerDocumento(url, yo.token);
                if (doc != null) restaurarBloqueos(c, new JSONObject(doc.getJSONObject("lista").getString("stringValue")));
                restaurarReportes(c, yo);
                Datos.prefs(c).edit().putBoolean("fb_restaurado", true).apply();
            }
            JSONObject motivos = new JSONObject();
            for (String n : Datos.reportados(c)) motivos.put(n, Datos.prefs(c).getString("motivo_" + n, "Spam"));
            JSONObject lista = new JSONObject().put("propios", new JSONArray(Datos.propios(c))).put("reportados", motivos)
                    .put("permitidos", new JSONArray(Datos.prefs(c).getStringSet("permitidos", new HashSet<>())))
                    .put("automaticos", new JSONArray(Datos.prefs(c).getStringSet("automaticos", new HashSet<>())));
            Nube.escribir(url, yo.token, new JSONObject().put("lista",
                    new JSONObject().put("stringValue", lista.toString())));
        } catch (IOException | JSONException x) {
            Datos.prefs(c).edit().putBoolean("bloqueos_sucios", true).apply();
            throw x;
        }
    }

    /** Recupera los números que mi cuenta ya reportó en la base de datos, aunque fuera con una versión anterior. */
    private static void restaurarReportes(Context c, Nube.Sesion yo) throws IOException, JSONException {
        JSONArray r = Nube.consultar(yo.token, new JSONObject().put("structuredQuery", new JSONObject()
                .put("from", new JSONArray().put(new JSONObject().put("collectionId", "reportes")))
                .put("where", new JSONObject().put("fieldFilter", new JSONObject()
                        .put("field", new JSONObject().put("fieldPath", "quienes")).put("op", "ARRAY_CONTAINS")
                        .put("value", new JSONObject().put("stringValue", yo.uid))))));
        Set<String> ya = Datos.reportados(c);
        JSONObject mios = new JSONObject();
        for (int i = 0; i < r.length(); i++) {
            JSONObject d = r.getJSONObject(i).optJSONObject("document");
            if (d == null) continue;
            String numero = d.getString("name").substring(d.getString("name").lastIndexOf('/') + 1);
            if (!ya.contains(numero)) mios.put(numero, "Spam");
        }
        restaurarBloqueos(c, new JSONObject().put("reportados", mios));
    }

    /** Suma lo guardado a lo que ya hay. Lo que desbloqueaste en este teléfono sigue desbloqueado. */
    private static void restaurarBloqueos(Context c, JSONObject lista) throws JSONException {
        Set<String> prefijos = Datos.prefijos(c), reportados = Datos.reportados(c);
        Set<String> automaticos = new HashSet<>(Datos.prefs(c).getStringSet("automaticos", new HashSet<>()));
        // Primero lo que desbloqueaste, para no volver a bloquearlo
        JSONArray d = lista.optJSONArray("permitidos");
        if (d != null) {
            Set<String> permitidos = new HashSet<>(Datos.prefs(c).getStringSet("permitidos", new HashSet<>()));
            for (int i = 0; i < d.length(); i++)
                if (!prefijos.contains(d.getString(i))) permitidos.add(d.getString(i));
            Datos.prefs(c).edit().putStringSet("permitidos", permitidos).apply();
        }
        android.content.SharedPreferences.Editor e = Datos.prefs(c).edit();
        JSONArray p = lista.optJSONArray("propios"), a = lista.optJSONArray("automaticos");
        for (int i = 0; p != null && i < p.length(); i++)
            if (!Datos.permitido(c, p.getString(i))) prefijos.add(p.getString(i));
        for (int i = 0; a != null && i < a.length(); i++)
            if (!Datos.permitido(c, a.getString(i))) automaticos.add(a.getString(i));
        JSONObject r = lista.optJSONObject("reportados");
        for (java.util.Iterator<String> i = r == null ? null : r.keys(); i != null && i.hasNext(); ) {
            String n = i.next();
            if (Datos.permitido(c, n)) continue;
            reportados.add(n);
            prefijos.add(n);
            e.putString("motivo_" + n, r.getString(n));
        }
        e.putStringSet("reportados", reportados).putStringSet("automaticos", automaticos).apply();
        Datos.guardarPrefijos(c, prefijos);
    }

    /** Nada se borra de la base de datos: desbloquear solo vale en este teléfono. */
    static void retirar(Context c, String numero) {
        enviado(c, numero);   // si el reporte aún no se envió, ya no se envía
    }

    private static void cambiar(Nube.Sesion yo, String numero) throws IOException, JSONException {
        String url = Nube.RAIZ + "reportes/" + URLEncoder.encode(numero, "UTF-8");
        JSONObject doc = Nube.leerDocumento(url, yo.token);
        JSONArray antes = doc == null ? null : doc.getJSONObject("quienes").getJSONObject("arrayValue").optJSONArray("values");
        JSONArray quienes = new JSONArray();
        boolean estaba = false;
        for (int i = 0; antes != null && i < antes.length(); i++) {
            if (yo.uid.equals(antes.getJSONObject(i).optString("stringValue"))) estaba = true;
            else quienes.put(antes.getJSONObject(i));
        }
        if (estaba) return;   // ya lo había reportado
        quienes.put(new JSONObject().put("stringValue", yo.uid));
        Nube.escribir(url, yo.token, new JSONObject()
                .put("quienes", new JSONObject().put("arrayValue", new JSONObject().put("values", quienes)))
                .put("total", new JSONObject().put("integerValue", Integer.toString(quienes.length()))));
    }

    private static void bajar(Context c, Nube.Sesion yo) throws IOException, JSONException {
        JSONObject filtro = new JSONObject().put("fieldFilter", new JSONObject()
                .put("field", new JSONObject().put("fieldPath", "total"))
                .put("op", "GREATER_THAN_OR_EQUAL")
                .put("value", new JSONObject().put("integerValue", Integer.toString(NECESARIOS))));
        JSONArray r = Nube.consultar(yo.token, new JSONObject().put("structuredQuery", new JSONObject()
                .put("from", new JSONArray().put(new JSONObject().put("collectionId", "reportes")))
                .put("where", filtro).put("limit", 5000)));
        java.util.Map<String, JSONObject> apelados = new java.util.HashMap<>();
        JSONArray a = Nube.consultar(yo.token, new JSONObject().put("structuredQuery", new JSONObject()
                .put("from", new JSONArray().put(new JSONObject().put("collectionId", "apelaciones")))
                .put("limit", 5000)));
        for (int i = 0; i < a.length(); i++) {
            JSONObject d = a.getJSONObject(i).optJSONObject("document");
            if (d != null) apelados.put(d.getString("name").substring(d.getString("name").lastIndexOf('/') + 1),
                    d.getJSONObject("fields"));
        }
        Set<String> lista = new HashSet<>();
        for (int i = 0; i < r.length(); i++) {
            JSONObject d = r.getJSONObject(i).optJSONObject("document");
            if (d == null) continue;
            String numero = d.getString("name").substring(d.getString("name").lastIndexOf('/') + 1);
            int estado = estado(entero(d.getJSONObject("fields"), "total"), apelados.get(numero));
            if (estado == MARCADO || estado == DE_POR_VIDA) lista.add(numero);
        }
        try {   // los que marcó el moderador
            JSONArray f = Nube.consultar(yo.token, new JSONObject().put("structuredQuery", new JSONObject()
                    .put("from", new JSONArray().put(new JSONObject().put("collectionId", "fijos")))
                    .put("limit", 5000)));
            for (int i = 0; i < f.length(); i++) {
                JSONObject d = f.getJSONObject(i).optJSONObject("document");
                if (d != null) lista.add(d.getString("name").substring(d.getString("name").lastIndexOf('/') + 1));
            }
        } catch (IOException x) { /* faltan las reglas nuevas: queda la lista de 3 reportes */ }
        // Cuántos números hay reportados en la base de datos (con al menos un reporte vigente)
        int reportados = Nube.contar(yo.token, new JSONObject()
                .put("from", new JSONArray().put(new JSONObject().put("collectionId", "reportes")))
                .put("where", new JSONObject().put("fieldFilter", new JSONObject()
                        .put("field", new JSONObject().put("fieldPath", "total")).put("op", "GREATER_THAN_OR_EQUAL")
                        .put("value", new JSONObject().put("integerValue", "1")))));
        Datos.prefs(c).edit().putInt("bd_reportados", reportados).apply();
        Datos.prefs(c).edit().putStringSet("comunidad", lista).putLong("comunidad_fecha", System.currentTimeMillis()).apply();
    }

    static void enSegundoPlano(Context c) {
        Context app = c.getApplicationContext();
        new Thread(() -> {
            try { sincronizar(app); } catch (Exception x) { /* se reintenta después */ }
        }).start();
    }
}
