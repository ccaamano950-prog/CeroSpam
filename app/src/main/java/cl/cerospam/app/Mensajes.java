package cl.cerospam.app;

import android.app.Notification;
import android.provider.Telephony;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/** Oculta el aviso de los SMS spam. El mensaje igual queda en la app de mensajes. */
public class Mensajes extends NotificationListenerService {
    @Override
    public void onNotificationPosted(StatusBarNotification n) {
        String appSms = Telephony.Sms.getDefaultSmsPackage(this);
        if (appSms == null || !appSms.equals(n.getPackageName())) return;
        CharSequence titulo = n.getNotification().extras.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence texto = n.getNotification().extras.getCharSequence(Notification.EXTRA_TEXT);
        String remitente = titulo == null ? "" : titulo.toString();
        if (!Reglas.pareceNumero(remitente)) return;   // contactos y avisos agrupados no se tocan
        if (Reglas.coincide(remitente, Datos.codigoPais(this), Datos.prefijos(this))
                || Reglas.textoSospechoso(texto == null ? null : texto.toString())) {
            cancelNotification(n.getKey());
            // Si ese número llama después, se avisa como "posible spam"
            java.util.Set<String> vistos = new java.util.HashSet<>(Datos.prefs(this).getStringSet("sms_spam", java.util.Collections.emptySet()));
            vistos.add(Reglas.normalizar(remitente, Datos.codigoPais(this)));
            Datos.prefs(this).edit().putStringSet("sms_spam", vistos).apply();
            Datos.anotar(this, "SMS de " + remitente);
        }
    }
}
