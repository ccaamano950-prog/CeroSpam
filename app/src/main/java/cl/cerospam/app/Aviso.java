package cl.cerospam.app;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;
import java.util.Set;

/** Muestra y dice quién está llamando, encima de la pantalla de llamada. */
final class Aviso {
    private Aviso() {}
    private static final Handler HILO = new Handler(Looper.getMainLooper());
    private static View vista;
    private static TextToSpeech voz;

    /** Nombre en los contactos, o null si no está (o no hay permiso). */
    static String contacto(Context c, String numero) {
        if (numero == null || numero.isEmpty()
                || c.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null;
        Uri u = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(numero));
        try (Cursor r = c.getContentResolver().query(u, new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME}, null, null, null)) {
            return r != null && r.moveToFirst() ? r.getString(0) : null;
        }
    }

    static void mostrar(Context contexto, String numero, String nombre, boolean sospechoso) {
        Context c = contexto.getApplicationContext();
        HILO.post(() -> {
            quitarAhora(c);
            String titulo = nombre != null ? nombre : sospechoso ? "Posible spam" : "Número desconocido";
            String frase = nombre != null ? "Te está llamando " + nombre
                    : sospechoso ? "Te está llamando posible spam, te sugiero bloquearlo"
                    : "Te está llamando un número desconocido";
            if (Settings.canDrawOverlays(c)) dibujar(c, numero, nombre, titulo, sospechoso);
            AudioManager audio = c.getSystemService(AudioManager.class);
            // En silencio o vibración no habla
            if (Datos.prefs(c).getBoolean("voz", true) && audio.getRingerMode() == AudioManager.RINGER_MODE_NORMAL) decir(c, frase);
            HILO.postDelayed(() -> quitarAhora(c), 45000);
        });
    }

    static void quitar(Context c) {
        Context app = c.getApplicationContext();
        HILO.post(() -> quitarAhora(app));
    }

    private static void decir(Context c, String frase) {
        voz = new TextToSpeech(c, estado -> {
            if (estado != TextToSpeech.SUCCESS || voz == null) return;
            voz.setLanguage(new Locale("es", "CL"));
            voz.speak(frase, TextToSpeech.QUEUE_FLUSH, null, "quien");
        });
    }

    private static void quitarAhora(Context c) {
        HILO.removeCallbacksAndMessages(null);
        if (voz != null) { voz.shutdown(); voz = null; }
        if (vista != null) {
            c.getSystemService(WindowManager.class).removeView(vista);
            vista = null;
        }
    }

    private static void dibujar(Context c, String numero, String nombre, String titulo, boolean sospechoso) {
        float d = c.getResources().getDisplayMetrics().density;
        LinearLayout caja = new LinearLayout(c);
        caja.setOrientation(LinearLayout.VERTICAL);
        caja.setPadding((int) (20 * d), (int) (16 * d), (int) (20 * d), (int) (16 * d));
        GradientDrawable fondo = new GradientDrawable();
        fondo.setColor(Color.parseColor(sospechoso ? "#7A2A12" : "#0E1A2B"));
        fondo.setCornerRadius(20 * d);
        caja.setBackground(fondo);
        linea(c, caja, "CeroSpam · llamada entrante", 13, Color.LTGRAY);
        linea(c, caja, titulo, 28, Color.WHITE);
        linea(c, caja, numero, 16, Color.LTGRAY);
        if (nombre == null && !numero.isEmpty()) {
            boton(c, caja, "Bloquear número", () -> {
                Set<String> set = Datos.prefijos(c);
                set.add(Reglas.normalizar(numero, Datos.codigoPais(c)));
                Datos.guardarPrefijos(c, set);
                Datos.anotar(c, "Bloqueaste " + numero);
                quitarAhora(c);
            });
            boton(c, caja, "Guardar contacto", () -> {
                c.startActivity(new Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI)
                        .putExtra(ContactsContract.Intents.Insert.PHONE, numero)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                quitarAhora(c);
            });
        }
        boton(c, caja, "Cerrar aviso", () -> quitarAhora(c));

        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP;
        p.y = (int) (60 * d);
        c.getSystemService(WindowManager.class).addView(caja, p);
        vista = caja;
    }

    private static void linea(Context c, LinearLayout caja, String t, int tam, int color) {
        TextView v = new TextView(c);
        v.setText(t);
        v.setTextSize(tam);
        v.setTextColor(color);
        v.setGravity(Gravity.CENTER);
        caja.addView(v);
    }

    private static void boton(Context c, LinearLayout caja, String t, Runnable alTocar) {
        Button b = new Button(c);
        b.setText(t);
        b.setAllCaps(false);
        b.setOnClickListener(v -> alTocar.run());
        caja.addView(b);
    }
}
