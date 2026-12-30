package cl.cerospam.app;

import android.app.NotificationManager;
import android.content.Context;
import java.io.IOException;
import java.util.HashSet;
import org.json.JSONException;
import org.json.JSONObject;

// ===== ELIMINAR MI CUENTA COMPLETA (llamar fuera del hilo principal) =====
final class Cuenta {
    private Cuenta() {}

    /** Borra los datos en el servidor y luego los del teléfono. false si el nombre registrado no se pudo borrar. */
    static boolean eliminar(Context c) throws IOException, JSONException {
        if (Nube.correo(c) != null) {
            if (Familia.compartoCon(c) != null) Familia.salir(c);
            if (Familia.miGrupo(c) != null) Familia.eliminar(c);
            for (String n : new HashSet<>(Datos.reportados(c))) Comunidad.retirar(c, n);
            Nube.Sesion yo = Nube.sesion(c);
            Nube.borrar(Nube.RAIZ + "usuarios/" + yo.uid + "/datos/bloqueos", yo.token);
            String base = Nube.RAIZ + "usuarios/" + yo.uid + "/respaldo/";
            JSONObject indice = Nube.leerDocumento(base + "indice", yo.token);
            if (indice != null) {
                String version = indice.getJSONObject("version").getString("stringValue");
                int partes = indice.getJSONObject("partes").getInt("integerValue");
                for (int i = 0; i < partes; i++) Nube.borrar(base + version + "_" + i, yo.token);
                Nube.borrar(base + "indice", yo.token);
            }
        }
        boolean nombreBorrado = true;
        if (Perfil.registrado(c)) {
            try {
                Nube.borrar(Nube.RAIZ + "perfiles/" + Datos.prefs(c).getString("numero", ""), Nube.anonima(c).token);
            } catch (IOException x) { nombreBorrado = false; }
        }
        if (Nube.correo(c) != null) Nube.borrarUsuario(Nube.sesion(c).token);
        if (!Datos.prefs(c).getString("anon_renovar", "").isEmpty()) {
            try { Nube.borrarUsuario(Nube.anonima(c).token); } catch (IOException x) { /* queda vacía */ }
        }
        Datos.prefs(c).edit().clear().apply();
        Foto.archivo(c).delete();
        c.getSystemService(NotificationManager.class).cancel(1);
        return nombreBorrado;
    }
}
