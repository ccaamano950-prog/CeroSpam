package cl.cerospam.app;

import android.net.Uri;
import android.telecom.Call;
import android.telecom.CallScreeningService;

/** Android avisa de cada llamada entrante de un número que no está en los contactos. */
public class Llamadas extends CallScreeningService {
    @Override
    public void onScreenCall(Call.Details d) {
        CallResponse.Builder r = new CallResponse.Builder();
        boolean avisar = false, sospechoso = false;
        String numero = "", nombre = null;
        if (d.getCallDirection() == Call.Details.DIRECTION_INCOMING) {
            Uri u = d.getHandle();
            if (u != null && u.getSchemeSpecificPart() != null) numero = u.getSchemeSpecificPart();
            String pais = Datos.codigoPais(this);
            nombre = Aviso.contacto(this, numero);
            boolean bloquear = numero.isEmpty()
                    ? Datos.prefs(this).getBoolean("ocultos", false)
                    : Datos.bloqueado(this, numero, nombre != null);
            sospechoso = nombre == null && !numero.isEmpty() && Reglas.esExtranjero(numero, pais);
            if (bloquear) {
                r.setDisallowCall(true).setRejectCall(true).setSkipNotification(true);
                Datos.prefs(this).edit().putInt("total_bloqueadas",
                        Datos.prefs(this).getInt("total_bloqueadas", 0) + 1).apply();
                Datos.anotar(this, "Llamada " + (numero.isEmpty() ? "de número oculto" : numero));
            } else avisar = true;
        }
        respondToCall(d, r.build());
        if (avisar) Aviso.mostrar(this, numero, nombre, sospechoso);
    }
}
