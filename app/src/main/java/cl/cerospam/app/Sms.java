package cl.cerospam.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;
import android.telephony.SmsMessage;

// ===== SMS QUE LLEGAN: se revisan dentro del teléfono y se avisa. El texto no se envía a ningún servidor =====
public class Sms extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if (!Telephony.Sms.Intents.SMS_RECEIVED_ACTION.equals(i.getAction())) return;
        if (!Datos.prefs(c).getBoolean("revisar_sms", false)) return;
        SmsMessage[] partes = Telephony.Sms.Intents.getMessagesFromIntent(i);
        if (partes == null || partes.length == 0) return;
        String de = partes[0].getDisplayOriginatingAddress();
        if (de == null) return;
        StringBuilder junto = new StringBuilder();
        for (SmsMessage p : partes) if (p.getMessageBody() != null) junto.append(p.getMessageBody());
        String texto = junto.toString();

        boolean numero = Reglas.pareceNumero(de);
        if (numero && Aviso.contacto(c, de) != null) return;   // contactos y emergencias nunca son spam
        boolean enLista = numero && Datos.bloqueado(c, de, false);
        // Como en Mensajes: remitente que no es de un celular de tu país. Los que traen códigos o claves no se tocan
        boolean remitente = numero && !enLista && !Datos.permitido(c, de) && !Reglas.traeClave(texto)
                && Reglas.remitenteSpam(de, Datos.codigoPais(c));
        if (remitente) Datos.bloquearAutomatico(c, de);
        boolean sospechoso = Reglas.textoSospechoso(texto);
        if (!enLista && !remitente && !sospechoso) return;
        avisar(c, de, texto, enLista || remitente);
    }

    private static void avisar(Context c, String de, String texto, boolean spam) {
        Idioma.cargar(c);
        NotificationManager n = c.getSystemService(NotificationManager.class);
        n.createNotificationChannel(new NotificationChannel("sms", Idioma.t("Mensajes sospechosos"),
                NotificationManager.IMPORTANCE_HIGH));
        // Al tocar el aviso se abre CeroSpam con el mensaje en la pestaña Mensajes
        Intent abrir = new Intent(c, MainActivity.class).setAction(Intent.ACTION_SEND)
                .putExtra(Intent.EXTRA_TEXT, texto).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        int id = (de + texto).hashCode();
        String detalle = Idioma.t(spam ? "Mensaje spam. No abras enlaces ni respondas."
                : "Parece una estafa. No abras el enlace.");
        n.notify(id, new Notification.Builder(c, "sms")
                .setSmallIcon(R.drawable.ic_bloqueo)
                .setContentTitle("⛔ " + de)
                .setContentText(detalle)
                .setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(c, id, abrir,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .build());
    }
}
