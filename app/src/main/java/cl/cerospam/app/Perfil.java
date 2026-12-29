package cl.cerospam.app;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.IOException;
import org.json.JSONException;
import org.json.JSONObject;

// ===== MI NOMBRE Y NÚMERO (llamar siempre fuera del hilo principal) =====
// No necesita correo ni contraseña: usa una sesión anónima. El número todavía no se verifica por SMS.
final class Perfil {
    private Perfil() {}

    static boolean registrado(Context c) {
        return Datos.prefs(c).getBoolean("perfil", false);
    }

    static void registrar(Context c, String numero, String nombre) throws IOException {
        if (Reglas.nombreProhibido(nombre))
            throw new IOException("No se permiten nombres de bancos, empresas ni instituciones");
        Nube.Sesion yo = Nube.anonima(c);
        String url = Nube.RAIZ + "perfiles/" + numero;
        JSONObject antes = Nube.leerDocumento(url, yo.token);
        try {
            boolean mio = antes == null || yo.uid.equals(texto(antes, "uid"));
            // Tras reinstalar, mi registro anterior sigue ahí: con el mismo nombre se da por bueno
            if (!mio && !nombre.equalsIgnoreCase(texto(antes, "nombre")))
                throw new IOException("Ese número ya está registrado con otro nombre");
            if (mio) Nube.escribir(url, yo.token, new JSONObject()
                    .put("nombre", new JSONObject().put("stringValue", nombre))
                    .put("uid", new JSONObject().put("stringValue", yo.uid)));
        } catch (JSONException x) { throw new IOException("Datos no válidos"); }
        SharedPreferences.Editor e = Datos.prefs(c).edit();
        e.putBoolean("perfil", true).putString("numero", numero).putString("nombre", nombre).apply();
    }

    /** Nombre con que se registró quien tiene ese número, o null. */
    static String buscar(Context c, String numero) throws IOException {
        String n = Reglas.normalizar(numero, Datos.codigoPais(c));
        if (!n.matches("\\+[0-9]{8,15}")) return null;
        JSONObject f = Nube.leerDocumento(Nube.RAIZ + "perfiles/" + n, Nube.anonima(c).token);
        String nombre = f == null ? "" : texto(f, "nombre");
        return nombre.isEmpty() ? null : nombre;
    }

    private static String texto(JSONObject campos, String clave) {
        JSONObject v = campos.optJSONObject(clave);
        return v == null ? "" : v.optString("stringValue", "");
    }
}
