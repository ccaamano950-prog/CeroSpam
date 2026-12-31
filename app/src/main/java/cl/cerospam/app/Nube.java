package cl.cerospam.app;

import android.content.Context;
import android.util.Base64;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import org.json.JSONException;
import org.json.JSONObject;

// ===== CUENTA Y RESPALDO EN FIREBASE (llamar siempre fuera del hilo principal) =====
final class Nube {
    private Nube() {}
    // Datos públicos de la app (google-services.json). Lo que protege los datos son las reglas de Firestore.
    private static final String CLAVE = "AIzaSyB_4v7rGZrrSkZX_Kr7jIDhwkvmSWhCZgw",
            CUENTAS = "https://identitytoolkit.googleapis.com/v1/accounts:",
            TOKEN = "https://securetoken.googleapis.com/v1/token?key=" + CLAVE,
            RAIZ_URL = "https://firestore.googleapis.com/v1/projects/cerospam-1/databases/(default)/documents/";
    static final String RAIZ = RAIZ_URL;
    private static final String DATOS = RAIZ_URL + "usuarios/";
    private static final int PARTE = 700_000;   // cada documento admite hasta 1 MB

    static final class Sesion {
        String uid, token;
    }

    static String correo(Context c) {
        return Datos.prefs(c).getString("fb_sesion", "").isEmpty() ? null : Datos.prefs(c).getString("fb_correo", "");
    }

    static void salir(Context c) {
        Datos.prefs(c).edit().remove("fb_sesion").remove("fb_correo")
                .remove("fb_restaurado").remove("moderador").remove("comunidad_fecha").apply();
    }

    // ===== CREAR CUENTA, ENTRAR Y OLVIDÉ MI CONTRASEÑA =====
    static void crear(String correo, String clave, String numero) throws IOException {
        try {
            JSONObject r = cuenta("signUp", new JSONObject().put("email", correo).put("password", clave)
                    .put("returnSecureToken", true));
            String token = r.getString("idToken");
            cuenta("sendOobCode", new JSONObject().put("requestType", "VERIFY_EMAIL").put("idToken", token));
        } catch (JSONException x) { throw new IOException("Respuesta no válida"); }
    }

    static void olvide(String correo) throws IOException {
        try { cuenta("sendOobCode", new JSONObject().put("requestType", "PASSWORD_RESET").put("email", correo)); }
        catch (JSONException x) { throw new IOException("Correo no válido"); }
    }

    static void entrar(Context c, String correo, String clave) throws IOException {
        try {
            JSONObject r = cuenta("signInWithPassword", new JSONObject().put("email", correo).put("password", clave)
                    .put("returnSecureToken", true));
            String token = r.getString("idToken");
            JSONObject usuario = cuenta("lookup", new JSONObject().put("idToken", token))
                    .getJSONArray("users").getJSONObject(0);
            if (!usuario.optBoolean("emailVerified")) {
                cuenta("sendOobCode", new JSONObject().put("requestType", "VERIFY_EMAIL").put("idToken", token));
                throw new IOException("Abre el enlace que te enviamos al correo y vuelve a tocar Entrar");
            }
            Datos.prefs(c).edit().putString("fb_sesion", r.getString("refreshToken")).putString("fb_correo", correo).apply();
        } catch (JSONException x) { throw new IOException("Respuesta no válida"); }
    }

    static Sesion sesion(Context c) throws IOException {
        String cuerpo = "grant_type=refresh_token&refresh_token="
                + URLEncoder.encode(Datos.prefs(c).getString("fb_sesion", ""), "UTF-8");
        Respuesta r = pedir("POST", TOKEN, null, "application/x-www-form-urlencoded",
                cuerpo.getBytes(StandardCharsets.UTF_8));
        if (r.estado >= 400) throw new IOException("Cierra sesión y vuelve a entrar");
        try {
            JSONObject j = new JSONObject(r.texto);
            Datos.prefs(c).edit().putString("fb_sesion", j.getString("refresh_token")).apply();
            Sesion s = new Sesion();
            s.uid = j.getString("user_id");
            s.token = j.getString("id_token");
            return s;
        } catch (JSONException x) { throw new IOException("Respuesta no válida"); }
    }

    // ===== SESIÓN ANÓNIMA: solo para registrar y consultar nombres =====
    static synchronized Sesion anonima(Context c) throws IOException {
        android.content.SharedPreferences p = Datos.prefs(c);
        Sesion s = new Sesion();
        if (System.currentTimeMillis() < p.getLong("anon_vence", 0)) {
            s.uid = p.getString("anon_uid", "");
            s.token = p.getString("anon_token", "");
            return s;
        }
        String guardado = p.getString("anon_renovar", "");
        try {
            String renovar;
            if (guardado.isEmpty()) {
                Respuesta r = pedir("POST", CUENTAS + "signUp?key=" + CLAVE, null, "application/json",
                        "{\"returnSecureToken\":true}".getBytes(StandardCharsets.UTF_8));
                if (r.estado >= 400) throw new IOException("Falta activar el acceso Anónimo en Firebase");
                JSONObject j = new JSONObject(r.texto);
                s.uid = j.getString("localId");
                s.token = j.getString("idToken");
                renovar = j.getString("refreshToken");
            } else {
                Respuesta r = pedir("POST", TOKEN, null, "application/x-www-form-urlencoded",
                        ("grant_type=refresh_token&refresh_token=" + URLEncoder.encode(guardado, "UTF-8"))
                                .getBytes(StandardCharsets.UTF_8));
                if (r.estado >= 400) throw new IOException("No se pudo conectar");
                JSONObject j = new JSONObject(r.texto);
                s.uid = j.getString("user_id");
                s.token = j.getString("id_token");
                renovar = j.getString("refresh_token");
            }
            p.edit().putString("anon_renovar", renovar).putString("anon_uid", s.uid).putString("anon_token", s.token)
                    .putLong("anon_vence", System.currentTimeMillis() + 3_000_000).apply();
            return s;
        } catch (JSONException x) { throw new IOException("Respuesta no válida"); }
    }

    static void borrarUsuario(String token) throws IOException {
        try { cuenta("delete", new JSONObject().put("idToken", token)); }
        catch (JSONException x) { throw new IOException("Respuesta no válida"); }
    }

    // ===== GUARDAR CONTACTOS =====
    /** Escribe las partes con un nombre nuevo y solo al final cambia el índice: nunca queda a medias. */
    static void subir(Context c, byte[] vcf) throws IOException {
        Sesion s = sesion(c);
        ByteArrayOutputStream comprimido = new ByteArrayOutputStream();
        try (GZIPOutputStream z = new GZIPOutputStream(comprimido)) { z.write(vcf); }
        byte[] datos = comprimido.toByteArray();
        String base = DATOS + s.uid + "/respaldo/", version = Long.toString(System.currentTimeMillis());
        JSONObject antes = leerDocumento(base + "indice", s.token);
        try {
            int partes = (datos.length + PARTE - 1) / PARTE;
            for (int i = 0; i < partes; i++) {
                byte[] trozo = Arrays.copyOfRange(datos, i * PARTE, Math.min(datos.length, (i + 1) * PARTE));
                escribir(base + version + "_" + i, s.token, new JSONObject().put("datos",
                        new JSONObject().put("bytesValue", Base64.encodeToString(trozo, Base64.NO_WRAP))));
            }
            escribir(base + "indice", s.token, new JSONObject()
                    .put("version", new JSONObject().put("stringValue", version))
                    .put("partes", new JSONObject().put("integerValue", Integer.toString(partes)))
                    .put("numero", new JSONObject().put("stringValue", Datos.prefs(c).getString("numero", ""))));
            if (antes != null) {   // borra el respaldo anterior
                String vieja = antes.getJSONObject("version").getString("stringValue");
                int n = antes.getJSONObject("partes").getInt("integerValue");
                for (int i = 0; i < n; i++) pedir("DELETE", base + vieja + "_" + i, s.token, null, null);
            }
        } catch (JSONException x) { throw new IOException("No se pudo preparar el respaldo"); }
    }

    // ===== RECUPERAR CONTACTOS =====
    static byte[] bajar(Context c) throws IOException {
        Sesion s = sesion(c);
        String base = DATOS + s.uid + "/respaldo/";
        JSONObject indice = leerDocumento(base + "indice", s.token);
        if (indice == null) throw new IOException("Todavía no tienes un respaldo guardado");
        try {
            String version = indice.getJSONObject("version").getString("stringValue");
            int partes = indice.getJSONObject("partes").getInt("integerValue");
            ByteArrayOutputStream comprimido = new ByteArrayOutputStream();
            for (int i = 0; i < partes; i++) {
                JSONObject p = leerDocumento(base + version + "_" + i, s.token);
                if (p == null) throw new IOException("El respaldo está incompleto");
                comprimido.write(Base64.decode(p.getJSONObject("datos").getString("bytesValue"), Base64.DEFAULT));
            }
            return leer(new GZIPInputStream(new ByteArrayInputStream(comprimido.toByteArray())));
        } catch (JSONException x) { throw new IOException("El respaldo no se pudo leer"); }
    }

    // ===== CONEXIÓN =====
    private static final class Respuesta {
        int estado;
        String texto;
    }

    private static JSONObject cuenta(String accion, JSONObject cuerpo) throws IOException, JSONException {
        Respuesta r = pedir("POST", CUENTAS + accion + "?key=" + CLAVE, null, "application/json",
                cuerpo.toString().getBytes(StandardCharsets.UTF_8));
        if (r.estado < 400) return new JSONObject(r.texto);
        String m = r.texto;
        if (m.contains("EMAIL_EXISTS")) throw new IOException("Ese correo ya tiene cuenta: toca Entrar");
        if (m.contains("INVALID_LOGIN") || m.contains("INVALID_PASSWORD") || m.contains("EMAIL_NOT_FOUND"))
            throw new IOException("Correo o contraseña incorrectos");
        if (m.contains("TOO_MANY")) throw new IOException("Demasiados intentos. Espera un rato");
        if (m.contains("OPERATION_NOT_ALLOWED") || m.contains("CONFIGURATION_NOT_FOUND"))
            throw new IOException("Falta activar Correo/contraseña en Firebase");
        throw new IOException(Idioma.t("No se pudo (error %s)", r.estado));
    }

    static JSONObject leerDocumento(String url, String token) throws IOException {
        Respuesta r = pedir("GET", url, token, null, null);
        if (r.estado == 404) return null;
        revisar(r);
        try { return new JSONObject(r.texto).getJSONObject("fields"); }
        catch (JSONException x) { throw new IOException("Respuesta no válida"); }
    }

    static void escribir(String url, String token, JSONObject campos) throws IOException, JSONException {
        revisar(pedir("PATCH", url, token, "application/json",
                new JSONObject().put("fields", campos).toString().getBytes(StandardCharsets.UTF_8)));
    }

    /** Cambia solo los campos indicados y deja el resto del documento como estaba. */
    static void escribirSolo(String url, String token, JSONObject campos) throws IOException, JSONException {
        StringBuilder mascara = new StringBuilder("?currentDocument.exists=true");
        for (java.util.Iterator<String> i = campos.keys(); i.hasNext(); )
            mascara.append("&updateMask.fieldPaths=").append(i.next());
        escribir(url + mascara, token, campos);
    }

    static org.json.JSONArray consultar(String token, JSONObject consulta) throws IOException {
        Respuesta r = pedir("POST", RAIZ.substring(0, RAIZ.length() - 1) + ":runQuery", token, "application/json",
                consulta.toString().getBytes(StandardCharsets.UTF_8));
        revisar(r);
        try { return new org.json.JSONArray(r.texto); }
        catch (JSONException x) { throw new IOException("Respuesta no válida"); }
    }

    /** Cuántos documentos cumplen la consulta, sin descargarlos. */
    static int contar(String token, JSONObject consulta) throws IOException {
        try {
            JSONObject cuerpo = new JSONObject().put("structuredAggregationQuery", new JSONObject()
                    .put("structuredQuery", consulta)
                    .put("aggregations", new org.json.JSONArray().put(new JSONObject()
                            .put("alias", "n").put("count", new JSONObject()))));
            Respuesta r = pedir("POST", RAIZ.substring(0, RAIZ.length() - 1) + ":runAggregationQuery", token,
                    "application/json", cuerpo.toString().getBytes(StandardCharsets.UTF_8));
            revisar(r);
            return new org.json.JSONArray(r.texto).getJSONObject(0).getJSONObject("result")
                    .getJSONObject("aggregateFields").getJSONObject("n").getInt("integerValue");
        } catch (JSONException x) { throw new IOException("Respuesta no válida"); }
    }

    static JSONObject listar(String url, String token) throws IOException {
        Respuesta r = pedir("GET", url, token, null, null);
        revisar(r);
        try { return new JSONObject(r.texto); }
        catch (JSONException x) { throw new IOException("Respuesta no válida"); }
    }

    static void borrar(String url, String token) throws IOException {
        Respuesta r = pedir("DELETE", url, token, null, null);
        if (r.estado != 404) revisar(r);
    }

    /** Cambia un solo campo de un documento que ya existe. false si ya no existe o no tengo permiso. */
    static boolean actualizar(String url, String token, String campo, JSONObject valor) throws IOException, JSONException {
        Respuesta r = pedir("PATCH", url + "?updateMask.fieldPaths=" + campo + "&currentDocument.exists=true", token,
                "application/json", new JSONObject().put("fields", new JSONObject().put(campo, valor))
                        .toString().getBytes(StandardCharsets.UTF_8));
        if (r.estado == 404 || r.estado == 403) return false;
        revisar(r);
        return true;
    }

    private static void revisar(Respuesta r) throws IOException {
        if (r.estado == 403) throw new IOException("Faltan las reglas en Firestore");
        if (r.estado == 404) throw new IOException("Falta crear la base de datos en Firestore");
        if (r.estado >= 400) throw new IOException(Idioma.t("Firebase respondió con error %s", r.estado));
    }

    private static Respuesta pedir(String metodo, String url, String token, String tipo, byte[] cuerpo) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        try {
            h.setConnectTimeout(20000);
            h.setReadTimeout(60000);
            h.setRequestMethod(metodo);
            if (token != null) h.setRequestProperty("Authorization", "Bearer " + token);
            if (cuerpo != null) {
                h.setRequestProperty("Content-Type", tipo);
                h.setDoOutput(true);
                try (OutputStream o = h.getOutputStream()) { o.write(cuerpo); }
            }
            Respuesta r = new Respuesta();
            r.estado = h.getResponseCode();
            r.texto = new String(leer(r.estado < 400 ? h.getInputStream() : h.getErrorStream()), StandardCharsets.UTF_8);
            return r;
        } finally {
            h.disconnect();
        }
    }

    private static byte[] leer(InputStream e) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        if (e != null) try (InputStream i = e) {
            byte[] tramo = new byte[8192];
            for (int n; (n = i.read(tramo)) > 0; ) o.write(tramo, 0, n);
        }
        return o.toByteArray();
    }
}
