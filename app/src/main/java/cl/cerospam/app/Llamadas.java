package cl.cerospam.app;

import android.net.Uri;
import android.telecom.Call;
import android.telecom.CallScreeningService;

/** Android avisa de cada llamada entrante de un número que no está en los contactos. */
public class Llamadas extends CallScreeningService {
    @Override
    public void onScreenCall(Call.Details d) {
        CallResponse.Builder r = new CallResponse.Builder();
        if (d.getCallDirection() == Call.Details.DIRECTION_INCOMING) {
            Uri u = d.getHandle();
            String numero = u == null ? "" : u.getSchemeSpecificPart();
            String pais = Datos.codigoPais(this);
            boolean bloquear;
            if (numero == null || numero.isEmpty()) bloquear = Datos.prefs(this).getBoolean("ocultos", false);
            else bloquear = Reglas.coincide(numero, pais, Datos.prefijos(this))
                    || (Datos.prefs(this).getBoolean("extranjeros", false) && Reglas.esExtranjero(numero, pais));
            if (bloquear) {
                r.setDisallowCall(true).setRejectCall(true).setSkipNotification(true);
                Datos.anotar(this, "Llamada " + (numero == null || numero.isEmpty() ? "de número oculto" : numero));
            }
        }
        respondToCall(d, r.build());
    }
}
