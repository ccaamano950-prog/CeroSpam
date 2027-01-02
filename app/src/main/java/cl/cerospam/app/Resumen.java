package cl.cerospam.app;

import android.content.Context;
import java.io.IOException;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.TreeMap;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

// ===== RESUMEN DIARIO POR PAÍS (día de 00:00 a 24:00, hora de Chile). Solo lo lee el moderador =====
final class Resumen {
    private Resumen() {}

    /** Fecha de hoy menos los días pedidos. */
    static String dia(int atras) {
        TimeZone zona = TimeZone.getTimeZone("America/Santiago");
        java.util.Calendar c = java.util.Calendar.getInstance(zona);
        c.add(java.util.Calendar.DAY_OF_MONTH, -atras);
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        f.setTimeZone(zona);
        return f.format(new Date(c.getTimeInMillis()));
    }

    /** Guarda el reporte con su día y si vino de una llamada o de un SMS. */
    static void enviar(Context c, Nube.Sesion yo, String numero) {
        String dia = Datos.prefs(c).getString("dia_" + numero, dia(0));
        String tipo = Datos.prefs(c).getBoolean("sms_" + numero, false) ? "sms" : "llamada";
        try {
            Nube.escribir(Nube.RAIZ + "diario/" + URLEncoder.encode(dia + "_" + numero + "_" + yo.uid, "UTF-8"), yo.token,
                    new JSONObject()
                            .put("dia", new JSONObject().put("stringValue", dia))
                            .put("numero", new JSONObject().put("stringValue", numero))
                            .put("tipo", new JSONObject().put("stringValue", tipo))
                            .put("uid", new JSONObject().put("stringValue", yo.uid)));
        } catch (IOException | JSONException x) { /* faltan las reglas nuevas: el reporte igual quedó guardado */ }
    }

    static String texto(Context c, String dia) throws IOException {
        Nube.Sesion yo = Nube.sesion(c);
        // país -> número -> {llamadas, SMS}
        Map<String, Map<String, int[]>> paises = new TreeMap<>();
        try {
            JSONArray r = Nube.consultar(yo.token, new JSONObject().put("structuredQuery", new JSONObject()
                    .put("from", new JSONArray().put(new JSONObject().put("collectionId", "diario")))
                    .put("where", new JSONObject().put("fieldFilter", new JSONObject()
                            .put("field", new JSONObject().put("fieldPath", "dia")).put("op", "EQUAL")
                            .put("value", new JSONObject().put("stringValue", dia))))
                    .put("limit", 5000)));
            for (int i = 0; i < r.length(); i++) {
                JSONObject d = r.getJSONObject(i).optJSONObject("document");
                if (d == null) continue;
                JSONObject f = d.getJSONObject("fields");
                String numero = f.getJSONObject("numero").getString("stringValue");
                String iso = Paises.deNumero(numero, "US");
                String pais = iso == null ? "Otros"
                        : new Locale("", iso).getDisplayCountry(new Locale("es")) + " " + Paises.codigo(iso);
                Map<String, int[]> numeros = paises.get(pais);
                if (numeros == null) paises.put(pais, numeros = new TreeMap<>());
                int[] n = numeros.get(numero);
                if (n == null) numeros.put(numero, n = new int[2]);
                n["sms".equals(f.getJSONObject("tipo").getString("stringValue")) ? 1 : 0]++;
            }
        } catch (JSONException x) { throw new IOException("Respuesta no válida"); }
        if (paises.isEmpty()) return "Sin reportes este día.";
        StringBuilder s = new StringBuilder();
        for (Map.Entry<String, Map<String, int[]>> p : paises.entrySet()) {
            int llamadas = 0, sms = 0;
            StringBuilder lista = new StringBuilder();
            for (Map.Entry<String, int[]> n : p.getValue().entrySet()) {
                int[] v = n.getValue();
                llamadas += v[0];
                sms += v[1];
                lista.append("  ").append(n.getKey()).append(": ").append(v[0]).append(" llamada, ")
                        .append(v[1]).append(" SMS\n");
            }
            s.append(p.getKey()).append("\nReportes: ").append(llamadas).append(" por llamada, ")
                    .append(sms).append(" por SMS\n").append(lista).append('\n');
        }
        return s.toString();
    }
}
