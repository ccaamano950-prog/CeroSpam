package cl.cerospam.app;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PixelFormat;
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
import android.widget.LinearLayout;
import android.widget.TextView;

/** Muestra y dice quién está llamando, encima de la pantalla de llamada. */
final class Aviso {
    private Aviso() {}
    private static final Handler HILO = new Handler(Looper.getMainLooper());
    private static View vista;
    private static TextToSpeech voz;
    private static int llamada;   // cambia cada vez que se quita el aviso

    /** Nombre del servicio de emergencia, o null si el número no lo es. */
    static String emergencia(Context c, String numero) {
        String n = "CL".equals(Datos.pais(c)) ? Emergencia.nombre(numero) : null;
        return n == null ? null : Idioma.t(n);
    }

    /** Nombre en los contactos o del servicio de emergencia, o null si no está. */
    static String contacto(Context c, String numero) {
        String guardado = enContactos(c, numero);
        return guardado != null ? guardado : emergencia(c, numero);
    }

    private static String enContactos(Context c, String numero) {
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
            Idioma.cargar(c);
            String titulo = nombre != null ? nombre : sospechoso ? "Posible spam" : "Número desconocido";
            String frase = nombre != null ? Idioma.t("Te está llamando %s", nombre)
                    : Idioma.t(sospechoso ? "Te está llamando posible spam, te sugiero bloquearlo"
                    : "Te está llamando un número desconocido");
            if (Settings.canDrawOverlays(c)) dibujar(c, numero, nombre, titulo, nombre == null && !sospechoso && !numero.isEmpty()
                    ? "No está en tus contactos · sin verificar" : null, sospechoso, null);
            HILO.postDelayed(() -> quitarAhora(c), 90000);   // por si el teléfono no avisa que terminó
            if (nombre != null || sospechoso || numero.isEmpty()) hablar(c, frase);
            if (!sospechoso && !numero.isEmpty()) buscarPerfil(c, numero, nombre, frase);
        });
    }

    /** Busca la foto (y el nombre) con que se registró en CeroSpam. */
    private static void buscarPerfil(Context c, String numero, String contacto, String frase) {
        int esta = llamada;
        Runnable sinNombre = () -> hablar(c, frase);
        // Si no está en mis contactos, espera como máximo 2,5 segundos antes de hablar
        if (contacto == null) HILO.postDelayed(sinNombre, 2500);
        new Thread(() -> {
            String[] perfil;
            try { perfil = Perfil.buscar(c, numero); }
            catch (Exception x) { return; }
            if (perfil == null) return;
            Bitmap foto = Foto.leer(perfil[1]);
            HILO.post(() -> {
                if (esta != llamada) return;   // ya contestaste o cortaron
                if (vista != null && (contacto == null || foto != null)) {
                    c.getSystemService(WindowManager.class).removeView(vista);
                    vista = null;
                    if (contacto != null) dibujar(c, numero, contacto, contacto, null, false, foto);
                    else dibujar(c, numero, null, perfil[0], "No está en tus contactos · sin verificar", false, foto);
                }
                if (contacto != null) return;
                HILO.removeCallbacks(sinNombre);
                if (voz != null) { voz.shutdown(); voz = null; }
                hablar(c, Idioma.t("Te está llamando %s, no está en tus contactos", perfil[0]));
            });
        }).start();
    }

    private static void hablar(Context c, String frase) {
        // En silencio o vibración no habla
        if (voz == null && Datos.prefs(c).getBoolean("voz", true)
                && c.getSystemService(AudioManager.class).getRingerMode() == AudioManager.RINGER_MODE_NORMAL)
            decir(c, frase);
    }

    static void quitar(Context c) {
        Context app = c.getApplicationContext();
        HILO.post(() -> quitarAhora(app));
    }

    private static void decir(Context c, String frase) {
        voz = new TextToSpeech(c, estado -> {
            if (estado != TextToSpeech.SUCCESS || voz == null) return;
            voz.setLanguage(Idioma.voz());
            repetir(c, frase, voz);
        });
    }

    /** Lo repite mientras suena. Se detiene al contestar o cortar (ver Telefono), o al silenciar. */
    private static void repetir(Context c, String frase, TextToSpeech propia) {
        if (voz == null || voz != propia) return;   // se cambió de frase o terminó la llamada
        if (c.getSystemService(AudioManager.class).getRingerMode() != AudioManager.RINGER_MODE_NORMAL) {
            voz.stop();
            return;
        }
        if (!voz.isSpeaking()) {
            // Tres veces seguidas, con una pausa; al terminar vuelve a empezar si sigue sonando
            for (int i = 0; i < 3; i++) {
                voz.speak(frase, TextToSpeech.QUEUE_ADD, null, "quien" + i);
                voz.playSilentUtterance(900, TextToSpeech.QUEUE_ADD, "pausa" + i);
            }
        }
        HILO.postDelayed(() -> repetir(c, frase, propia), 1000);
    }

    private static void quitarAhora(Context c) {
        llamada++;
        HILO.removeCallbacksAndMessages(null);
        if (voz != null) { voz.shutdown(); voz = null; }
        if (vista != null) {
            c.getSystemService(WindowManager.class).removeView(vista);
            vista = null;
        }
    }

    // ===== TARJETA DE LLAMADA: foto de quien llama, nombre y botones =====
    private static void dibujar(Context c, String numero, String nombre, String titulo, String nota,
                                boolean sospechoso, Bitmap foto) {
        Estilo e = new Estilo(c);
        LinearLayout tarjeta = e.columna();
        tarjeta.setBackground(e.redondo(Color.WHITE, 28));
        tarjeta.setClipToOutline(true);

        LinearLayout arriba = e.columna();
        arriba.setGravity(Gravity.CENTER_HORIZONTAL);
        arriba.setPadding(e.dp(20), e.dp(16), e.dp(20), e.dp(18));
        int c1 = sospechoso ? Estilo.ROJO : Estilo.VERDE, c2 = sospechoso ? 0xFF6E1414 : Estilo.NOCHE;
        arriba.setBackground(e.degradado(c1, c2, 0));

        arriba.addView(e.texto("CeroSpam · llamada entrante", 13, 0xDDFFFFFF, false));
        if (foto != null) arriba.addView(Foto.circulo(c, e, foto, 104), e.caja(104, 104, 10));
        else arriba.addView(e.avatar(nombre, sospechoso, 76), e.caja(76, 76, 10));
        TextView t = e.texto("", 28, Color.WHITE, true);
        t.setText(nombre == null && foto == null ? Idioma.t(titulo) : titulo);   // un nombre no se traduce
        t.setGravity(Gravity.CENTER);
        arriba.addView(t);
        if (!numero.isEmpty()) arriba.addView(e.texto(numero, 16, 0xDDFFFFFF, false));
        if (nota != null) arriba.addView(e.texto(nota, 13, 0xDDFFFFFF, false));
        tarjeta.addView(arriba, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout fila = new LinearLayout(c);
        fila.setPadding(e.dp(8), e.dp(12), e.dp(8), e.dp(12));
        if (nombre == null && !numero.isEmpty()) {
            fila.addView(e.accion(R.drawable.ic_bloqueo, "Bloquear", Estilo.ROJO, () -> {
                Datos.bloquearSoloAqui(c, numero);
                quitarAhora(c);
            }), e.parte());
            fila.addView(e.accion(R.drawable.ic_reportar, "Reportar", 0xFFC76A00, () -> {
                Datos.reportar(c, numero, "Spam");
                quitarAhora(c);
            }), e.parte());
            fila.addView(e.accion(R.drawable.ic_guardar, "Guardar", Estilo.VERDE, () -> {
                c.startActivity(new Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI)
                        .putExtra(ContactsContract.Intents.Insert.PHONE, numero)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                quitarAhora(c);
            }), e.parte());
        }
        fila.addView(e.accion(R.drawable.ic_listo, "Cerrar", Estilo.GRIS, () -> quitarAhora(c)), e.parte());
        tarjeta.addView(fila, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout marco = e.columna();
        marco.setLayoutDirection(Idioma.derechaAIzquierda() ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        marco.setPadding(e.dp(12), 0, e.dp(12), 0);
        marco.addView(tarjeta, new LinearLayout.LayoutParams(-1, -2));

        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP;
        p.y = e.dp(40);
        c.getSystemService(WindowManager.class).addView(marco, p);
        vista = marco;
    }
}
