package cl.cerospam.app;

import android.content.Context;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.json.JSONException;
import org.json.JSONObject;

// ===== CUENTA Y RESPALDO EN LA NUBE (llamar siempre fuera del hilo principal) =====
final class Nube {
    private Nube() {}
    // La clave "publishable" es pública; las claves secretas viven solo en el servidor
    private static final String URL_SB = "https://kecbiwiuamgicpzsnizl.supabase.co",
            CLAVE = "sb_publishable_PT9wprAXdWwJNmiT4bg2nA_bqxmI-Ro";

    static String correo(Context c) {
        return Datos.prefs(c).getString("sesion", "").isEmpty() ? null : Datos.prefs(c).getString("correo", "");
    }

    static void salir(Context c) {
        Datos.prefs(c).edit().remove("sesion").remove("correo").apply();
    }

    static void crear(String correo, String clave, String numero) throws IOException {
        try {
            json("/auth/v1/signup", new JSONObject().put("email", correo).put("password", clave)
                    .put("data", new JSONObject().put("numero", numero)));
        } catch (JSONException x) { throw new IOException("Datos no válidos"); }
    }

    static void olvide(String correo) throws IOException {
        try { json("/auth/v1/recover", new JSONObject().put("email", correo)); }
        catch (JSONException x) { throw new IOException("Correo no válido"); }
    }

    static void entrar(Context c, String correo, String clave) throws IOException {
        try {
            guardarSesion(c, new JSONObject(json("/auth/v1/token?grant_type=password",
                    new JSONObject().put("email", correo).put("password", clave))), correo);
        } catch (JSONException x) { throw new IOException("Respuesta no válida"); }
    }

    private static void guardarSesion(Context c, JSONObject r, String correo) throws JSONException {
        Datos.prefs(c).edit().putString("sesion", r.getString("refresh_token")).putString("correo", correo).apply();
    }

    private static String acceso(Context c) throws IOException {
        try {
            JSONObject r = new JSONObject(json("/auth/v1/token?grant_type=refresh_token",
                    new JSONObject().put("refresh_token", Datos.prefs(c).getString("sesion", ""))));
            guardarSesion(c, r, Datos.prefs(c).getString("correo", ""));
            return r.getString("access_token");
        } catch (JSONException x) { throw new IOException("Vuelve a entrar con tu correo"); }
    }

    static void subir(Context c, byte[] vcf) throws IOException {
        pedir("PUT", "/functions/v1/cerospam", acceso(c), "text/x-vcard", vcf);
    }

    static byte[] bajar(Context c) throws IOException {
        return pedir("GET", "/functions/v1/cerospam", acceso(c), null, null);
    }

    private static String json(String ruta, JSONObject cuerpo) throws IOException {
        return new String(pedir("POST", ruta, null, "application/json",
                cuerpo.toString().getBytes(StandardCharsets.UTF_8)), StandardCharsets.UTF_8);
    }

    private static byte[] pedir(String metodo, String ruta, String token, String tipo, byte[] cuerpo) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(URL_SB + ruta).openConnection();
        try {
            h.setConnectTimeout(20000);
            h.setReadTimeout(60000);
            h.setRequestMethod(metodo);
            h.setRequestProperty("apikey", CLAVE);
            if (token != null) h.setRequestProperty("Authorization", "Bearer " + token);
            if (cuerpo != null) {
                h.setRequestProperty("Content-Type", tipo);
                h.setDoOutput(true);
                try (OutputStream o = h.getOutputStream()) { o.write(cuerpo); }
            }
            int estado = h.getResponseCode();
            byte[] datos = leer(estado < 400 ? h.getInputStream() : h.getErrorStream());
            if (estado >= 400) throw new IOException(motivo(estado, new String(datos, StandardCharsets.UTF_8)));
            return datos;
        } finally {
            h.disconnect();
        }
    }

    private static String motivo(int estado, String r) {
        if (estado == 429) return "Demasiados intentos. Espera un rato.";
        if (r.contains("Email not confirmed")) return "Primero abre el enlace que llegó a tu correo.";
        if (r.contains("Invalid login")) return "Correo o contraseña incorrectos.";
        if (r.startsWith("{")) return "No se pudo (error " + estado + ").";
        return r;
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
