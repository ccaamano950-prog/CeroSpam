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
            boolean bloquear = false;
            if (nombre == null) {   // los contactos nunca se bloquean
                if (numero.isEmpty()) bloquear = Datos.prefs(this).getBoolean("ocultos", false);
                else bloquear = Reglas.coincide(numero, pais, Datos.prefijos(this))
                        || (Datos.prefs(this).getBoolean("extranjeros", false) && Reglas.esExtranjero(numero, pais));
                sospechoso = !numero.isEmpty() && (Reglas.esExtranjero(numero, pais)
                        || Datos.prefs(this).getStringSet("sms_spam", java.util.Collections.emptySet())
                                .contains(Reglas.normalizar(numero, pais)));
            }
            if (bloquear) {
                r.setDisallowCall(true).setRejectCall(true).setSkipNotification(true);
                Datos.anotar(this, "Llamada " + (numero.isEmpty() ? "de número oculto" : numero));
            } else avisar = true;
        }
        respondToCall(d, r.build());
        if (avisar) Aviso.mostrar(this, numero, nombre, sospechoso);
    }
}
