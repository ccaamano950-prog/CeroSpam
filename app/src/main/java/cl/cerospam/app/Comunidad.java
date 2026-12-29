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

    static Set<String> numeros(Context c) {
        return Datos.prefs(c).getStringSet("comunidad", new HashSet<>());
    }

    /** Anota el número para enviarlo. Los contactos y los prefijos cortos nunca se envían. */
    static synchronized void anotar(Context c, String numero) {
        if (!numero.matches("\\+[0-9]{9,15}") || Aviso.contacto(c, numero) != null) return;
        Set<String> s = new HashSet<>(Datos.prefs(c).getStringSet("por_enviar", new HashSet<>()));
        s.add(numero);
        Datos.prefs(c).edit().putStringSet("por_enviar", s).apply();
    }

    private static synchronized void enviado(Context c, String numero) {
        Set<String> s = new HashSet<>(Datos.prefs(c).getStringSet("por_enviar", new HashSet<>()));
        s.remove(numero);
        Datos.prefs(c).edit().putStringSet("por_enviar", s).apply();
    }

    /** Envía mis bloqueos pendientes y baja la lista común. Requiere cuenta; fuera del hilo principal. */
    static void sincronizar(Context c) throws IOException {
        if (Nube.correo(c) == null) return;
        Set<String> pendientes = new HashSet<>(Datos.prefs(c).getStringSet("por_enviar", new HashSet<>()));
        boolean toca = System.currentTimeMillis() - Datos.prefs(c).getLong("comunidad_fecha", 0) > CADA;
        if (pendientes.isEmpty() && !toca) return;
        Nube.Sesion yo = Nube.sesion(c);
        try {
            for (String n : pendientes) {
                cambiar(yo, n, true);
                enviado(c, n);
            }
            if (toca) bajar(c, yo);
        } catch (JSONException x) { throw new IOException("Respuesta no válida"); }
    }

    /** Al desbloquear retiro mi reporte. */
    static void retirar(Context c, String numero) throws IOException {
        enviado(c, numero);
        if (Nube.correo(c) == null || !numero.matches("\\+[0-9]{9,15}")) return;
        try { cambiar(Nube.sesion(c), numero, false); }
        catch (JSONException x) { throw new IOException("Respuesta no válida"); }
    }

    private static void cambiar(Nube.Sesion yo, String numero, boolean sumar) throws IOException, JSONException {
        String url = Nube.RAIZ + "reportes/" + URLEncoder.encode(numero, "UTF-8");
        JSONObject doc = Nube.leerDocumento(url, yo.token);
        JSONArray antes = doc == null ? null : doc.getJSONObject("quienes").getJSONObject("arrayValue").optJSONArray("values");
        JSONArray quienes = new JSONArray();
        boolean estaba = false;
        for (int i = 0; antes != null && i < antes.length(); i++) {
            if (yo.uid.equals(antes.getJSONObject(i).optString("stringValue"))) estaba = true;
            else quienes.put(antes.getJSONObject(i));
        }
        if (sumar == estaba) return;   // ya está como debe
        if (sumar) quienes.put(new JSONObject().put("stringValue", yo.uid));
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
        Set<String> lista = new HashSet<>();
        for (int i = 0; i < r.length(); i++) {
            JSONObject d = r.getJSONObject(i).optJSONObject("document");
            if (d != null) lista.add(d.getString("name").substring(d.getString("name").lastIndexOf('/') + 1));
        }
        Datos.prefs(c).edit().putStringSet("comunidad", lista).putLong("comunidad_fecha", System.currentTimeMillis()).apply();
    }

    static void enSegundoPlano(Context c) {
        Context app = c.getApplicationContext();
        new Thread(() -> {
            try { sincronizar(app); } catch (Exception x) { /* se reintenta después */ }
        }).start();
    }
}
