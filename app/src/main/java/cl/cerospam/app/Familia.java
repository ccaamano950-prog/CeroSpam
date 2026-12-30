package cl.cerospam.app;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.provider.CallLog;
import java.io.IOException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

// ===== GRUPO FAMILIAR (llamar siempre fuera del hilo principal) =====
// Cada integrante acepta antes de compartir, ve un aviso permanente y puede salir cuando quiera.
final class Familia {
    private Familia() {}
    static final int MAXIMO = 30;
    private static final String LETRAS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    static final class Integrante {
        String uid, nombre, numero, llamadas;
        java.util.Set<String> bloqueados;   // los que el administrador bloqueó en ese teléfono
    }

    static final class Invitacion {
        String codigo, grupo, nombreGrupo, numero;
    }

    /** Nombre del grupo en el que comparto mis llamadas, o null. */
    static String compartoCon(Context c) {
        return Datos.prefs(c).getString("fam_nombre", null);
    }

    private static String grupos(String ruta) {
        return Nube.RAIZ + "grupos/" + ruta;
    }

    private static JSONObject s(String v) throws JSONException {
        return new JSONObject().put("stringValue", v);
    }

    private static String s(JSONObject campos, String clave) {
        JSONObject v = campos.optJSONObject(clave);
        return v == null ? "" : v.optString("stringValue", "");
    }

    // ===== ADMINISTRADOR =====
    /** Nombre del grupo que administro, o null si no tengo. */
    static String miGrupo(Context c) throws IOException {
        Nube.Sesion yo = Nube.sesion(c);
        JSONObject g = Nube.leerDocumento(grupos(yo.uid), yo.token);
        return g == null ? null : s(g, "nombre");
    }

    static void crear(Context c, String nombre) throws IOException {
        Nube.Sesion yo = Nube.sesion(c);
        try { Nube.escribir(grupos(yo.uid), yo.token, new JSONObject().put("nombre", s(nombre))); }
        catch (JSONException x) { throw new IOException("Nombre no válido"); }
    }

    /** Crea un código de un solo uso, válido 30 minutos y solo para ese número. */
    static String invitar(Context c, String nombreGrupo, String numero) throws IOException {
        Nube.Sesion yo = Nube.sesion(c);
        SecureRandom azar = new SecureRandom();
        StringBuilder codigo = new StringBuilder();
        for (int i = 0; i < 8; i++) codigo.append(LETRAS.charAt(azar.nextInt(LETRAS.length())));
        try {
            Nube.escribir(Nube.RAIZ + "invitaciones/" + codigo, yo.token, new JSONObject()
                    .put("grupo", s(yo.uid)).put("nombre", s(nombreGrupo)).put("numero", s(numero))
                    .put("vence", new JSONObject().put("timestampValue", Instant.now().plusSeconds(1800).toString())));
        } catch (JSONException x) { throw new IOException("No se pudo crear la invitación"); }
        return codigo.toString();
    }

    static List<Integrante> integrantes(Context c) throws IOException {
        Nube.Sesion yo = Nube.sesion(c);
        List<Integrante> lista = new ArrayList<>();
        JSONObject r = Nube.listar(grupos(yo.uid) + "/miembros?pageSize=30", yo.token);
        JSONArray docs = r.optJSONArray("documents");
        for (int i = 0; docs != null && i < docs.length(); i++) {
            JSONObject d = docs.optJSONObject(i), f = d.optJSONObject("fields");
            if (f == null) continue;
            Integrante m = new Integrante();
            m.uid = d.optString("name").substring(d.optString("name").lastIndexOf('/') + 1);
            m.nombre = s(f, "nombre");
            m.numero = s(f, "numero");
            m.llamadas = s(f, "llamadas");
            m.bloqueados = conjunto(s(f, "bloqueados"));
            lista.add(m);
        }
        return lista;
    }

    private static java.util.Set<String> conjunto(String json) {
        java.util.Set<String> s = new java.util.TreeSet<>();
        try {
            JSONArray a = new JSONArray(json.isEmpty() ? "[]" : json);
            for (int i = 0; i < a.length(); i++) s.add(a.getString(i));
        } catch (JSONException x) { /* lista vacía */ }
        return s;
    }

    /** El administrador bloquea o desbloquea números en el teléfono de un integrante. */
    static void bloquearEn(Context c, Integrante m, java.util.Set<String> numeros) throws IOException {
        Nube.Sesion yo = Nube.sesion(c);
        try {
            if (!Nube.actualizar(grupos(yo.uid) + "/miembros/" + m.uid, yo.token, "bloqueados",
                    s(new JSONArray(numeros).toString())))
                throw new IOException("Faltan las reglas nuevas en Firestore, o ya no está en el grupo");
        } catch (JSONException x) { throw new IOException("No se pudo guardar"); }
    }

    static void quitar(Context c, String uid) throws IOException {
        Nube.Sesion yo = Nube.sesion(c);
        Nube.borrar(grupos(yo.uid) + "/miembros/" + uid, yo.token);
    }

    static void eliminar(Context c) throws IOException {
        for (Integrante m : integrantes(c)) quitar(c, m.uid);
        Nube.Sesion yo = Nube.sesion(c);
        Nube.borrar(grupos(yo.uid), yo.token);
    }

    // ===== INTEGRANTE =====
    static Invitacion revisar(Context c, String codigo, String numero) throws IOException {
        Nube.Sesion yo = Nube.sesion(c);
        String limpio = codigo.trim().toUpperCase().replaceAll("[^A-Z0-9]", "");
        JSONObject f = limpio.length() != 8 ? null : Nube.leerDocumento(Nube.RAIZ + "invitaciones/" + limpio, yo.token);
        if (f == null || !s(f, "numero").equals(Reglas.normalizar(numero, Datos.codigoPais(c))))
            throw new IOException("El código no corresponde a ese número o ya se usó");
        Invitacion i = new Invitacion();
        i.codigo = limpio;
        i.grupo = s(f, "grupo");
        i.nombreGrupo = s(f, "nombre");
        i.numero = s(f, "numero");
        return i;
    }

    static void aceptar(Context c, Invitacion i, String miNombre) throws IOException {
        Nube.Sesion yo = Nube.sesion(c);
        try {
            Nube.escribir(grupos(i.grupo) + "/miembros/" + yo.uid, yo.token, new JSONObject()
                    .put("nombre", s(miNombre)).put("numero", s(i.numero)).put("codigo", s(i.codigo)).put("llamadas", s("[]")));
        } catch (JSONException x) { throw new IOException("No se pudo entrar al grupo"); }
        Datos.prefs(c).edit().putString("fam_grupo", i.grupo).putString("fam_nombre", i.nombreGrupo)
                .putLong("fam_desde", System.currentTimeMillis()).apply();
        Nube.borrar(Nube.RAIZ + "invitaciones/" + i.codigo, yo.token);
        mostrarAviso(c);
    }

    static void salir(Context c) throws IOException {
        Nube.Sesion yo = Nube.sesion(c);
        Nube.borrar(grupos(Datos.prefs(c).getString("fam_grupo", "")) + "/miembros/" + yo.uid, yo.token);
        olvidar(c);
    }

    private static void olvidar(Context c) {
        Datos.prefs(c).edit().remove("fam_grupo").remove("fam_nombre").remove("fam_desde")
                .remove("familia_bloqueados").apply();
        c.getSystemService(NotificationManager.class).cancel(1);
    }

    /** Envía las llamadas recibidas desde que acepté (número, nombre, fecha y si contesté). Nada más. */
    static void compartir(Context c) throws IOException {
        if (compartoCon(c) == null || Nube.correo(c) == null
                || c.checkSelfPermission(Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) return;
        JSONArray llamadas = new JSONArray();
        try (Cursor r = c.getContentResolver().query(CallLog.Calls.CONTENT_URI,
                new String[]{CallLog.Calls.NUMBER, CallLog.Calls.DATE, CallLog.Calls.TYPE},
                CallLog.Calls.DATE + " >= ? AND " + CallLog.Calls.TYPE + " != ?",
                new String[]{String.valueOf(Datos.prefs(c).getLong("fam_desde", System.currentTimeMillis())),
                        String.valueOf(CallLog.Calls.OUTGOING_TYPE)}, CallLog.Calls.DATE + " DESC")) {
            while (r != null && llamadas.length() < 100 && r.moveToNext()) {
                String numero = r.getString(0), nombre = Aviso.contacto(c, numero);
                llamadas.put(new JSONObject().put("n", numero == null || numero.isEmpty() ? "Número oculto" : numero)
                        .put("q", nombre == null ? "" : nombre).put("f", r.getLong(1))
                        .put("c", r.getInt(2) == CallLog.Calls.INCOMING_TYPE));
            }
        } catch (JSONException x) { throw new IOException("No se pudo leer el registro"); }
        Nube.Sesion yo = Nube.sesion(c);
        try {
            boolean sigo = Nube.actualizar(grupos(Datos.prefs(c).getString("fam_grupo", "")) + "/miembros/" + yo.uid,
                    yo.token, "llamadas", s(llamadas.toString()));
            if (!sigo) { olvidar(c); return; }   // el administrador me quitó
            JSONObject mio = Nube.leerDocumento(grupos(Datos.prefs(c).getString("fam_grupo", "")) + "/miembros/" + yo.uid,
                    yo.token);
            if (mio != null) Datos.prefs(c).edit().putStringSet("familia_bloqueados", conjunto(s(mio, "bloqueados"))).apply();
        } catch (JSONException x) { throw new IOException("No se pudo compartir"); }
    }

    // ===== AVISO PERMANENTE PARA QUIEN COMPARTE =====
    static void mostrarAviso(Context c) {
        if (compartoCon(c) == null) return;
        NotificationManager n = c.getSystemService(NotificationManager.class);
        n.createNotificationChannel(new NotificationChannel("familia", "Grupo familiar", NotificationManager.IMPORTANCE_LOW));
        n.notify(1, new Notification.Builder(c, "familia")
                .setSmallIcon(R.drawable.ic_telefono)
                .setContentTitle("Compartes tus llamadas recibidas")
                .setContentText("Con el grupo " + compartoCon(c) + ". Toca para ver o salir.")
                .setOngoing(true)
                .setContentIntent(PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE))
                .build());
    }
}
