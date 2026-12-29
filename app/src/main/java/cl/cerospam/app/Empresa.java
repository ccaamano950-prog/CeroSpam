package cl.cerospam.app;

import android.content.Context;
import java.io.IOException;
import org.json.JSONException;
import org.json.JSONObject;

// ===== REGISTRO DE EMPRESA (llamar siempre fuera del hilo principal) =====
// Queda "pendiente" hasta que se revise a mano en la consola de Firebase.
final class Empresa {
    private Empresa() {}

    /** Valida el dígito verificador de un RUT chileno. Acepta puntos y guion. */
    static boolean rutValido(String rut) {
        String r = rut.replaceAll("[.\\- ]", "").toUpperCase();
        if (!r.matches("[0-9]{7,8}[0-9K]")) return false;
        int suma = 0, factor = 2;
        for (int i = r.length() - 2; i >= 0; i--) {
            suma += (r.charAt(i) - '0') * factor;
            factor = factor == 7 ? 2 : factor + 1;
        }
        int d = 11 - suma % 11;
        char esperado = d == 11 ? '0' : d == 10 ? 'K' : (char) ('0' + d);
        return r.charAt(r.length() - 1) == esperado;
    }

    /** true si el correo es de un dominio propio y no de un servicio gratuito. */
    static boolean correoInstitucional(String correo) {
        return correo != null && correo.contains("@") && !correo.toLowerCase()
                .matches(".*@(gmail|hotmail|outlook|yahoo|live|icloud|msn|proton|protonmail)\\..*");
    }

    /** Estado de mi registro ("pendiente", "aprobada"...) o null si no me he registrado. */
    static String estado(Context c) throws IOException {
        Nube.Sesion yo = Nube.sesion(c);
        JSONObject f = Nube.leerDocumento(Nube.RAIZ + "empresas/" + yo.uid, yo.token);
        JSONObject v = f == null ? null : f.optJSONObject("estado");
        return v == null ? null : v.optString("stringValue");
    }

    static void registrar(Context c, String nombre, String rut, String representante) throws IOException {
        Nube.Sesion yo = Nube.sesion(c);
        try {
            Nube.escribir(Nube.RAIZ + "empresas/" + yo.uid, yo.token, new JSONObject()
                    .put("nombre", s(nombre)).put("rut", s(rut)).put("representante", s(representante))
                    .put("correo", s(Nube.correo(c))).put("estado", s("pendiente")));
        } catch (JSONException x) { throw new IOException("Datos no válidos"); }
    }

    private static JSONObject s(String v) throws JSONException {
        return new JSONObject().put("stringValue", v);
    }
}
