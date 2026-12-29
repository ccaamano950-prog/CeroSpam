package cl.cerospam.app;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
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
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;
import java.util.Locale;

/** Muestra y dice quién está llamando, encima de la pantalla de llamada. */
final class Aviso {
    private Aviso() {}
    private static final Handler HILO = new Handler(Looper.getMainLooper());
    private static View vista;
    private static TextToSpeech voz;
    private static int llamada;   // cambia cada vez que se quita el aviso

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
            if (Settings.canDrawOverlays(c)) dibujar(c, numero, nombre, titulo, null, sospechoso);
            HILO.postDelayed(() -> quitarAhora(c), 90000);   // por si el teléfono no avisa que terminó
            if (nombre != null || sospechoso || numero.isEmpty()) hablar(c, frase);
            else buscarNombre(c, numero, frase);
        });
    }

    /** No está en mis contactos: busca si se registró en CeroSpam. Espera como máximo 2,5 segundos para hablar. */
    private static void buscarNombre(Context c, String numero, String frase) {
        int esta = llamada;
        Runnable sinNombre = () -> hablar(c, frase);
        HILO.postDelayed(sinNombre, 2500);
        new Thread(() -> {
            String registrado;
            try { registrado = Perfil.buscar(c, numero); }
            catch (Exception x) { return; }
            if (registrado == null) return;
            HILO.post(() -> {
                if (esta != llamada) return;   // ya contestaste o cortaron
                HILO.removeCallbacks(sinNombre);
                if (vista != null) {
                    c.getSystemService(WindowManager.class).removeView(vista);
                    vista = null;
                    dibujar(c, numero, null, registrado, "No está en tus contactos · nombre sin verificar", false);
                }
                if (voz != null) { voz.shutdown(); voz = null; }
                hablar(c, "Te está llamando " + registrado + ", no está en tus contactos");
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
            voz.setLanguage(new Locale("es", "CL"));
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

    // ===== TARJETA DE LLAMADA: tu foto de portada, quién llama y botones =====
    private static void dibujar(Context c, String numero, String nombre, String titulo, String nota,
                                boolean sospechoso) {
        Estilo e = new Estilo(c);
        LinearLayout tarjeta = e.columna();
        tarjeta.setBackground(e.redondo(Color.WHITE, 28));
        tarjeta.setClipToOutline(true);

        LinearLayout arriba = e.columna();
        arriba.setGravity(Gravity.CENTER_HORIZONTAL);
        arriba.setPadding(e.dp(20), e.dp(16), e.dp(20), e.dp(18));
        int c1 = sospechoso ? Estilo.ROJO : Estilo.VERDE, c2 = sospechoso ? 0xFF6E1414 : Estilo.NOCHE;
        File foto = new File(c.getFilesDir(), "portada.jpg");
        Bitmap portada = foto.exists() ? BitmapFactory.decodeFile(foto.getPath()) : null;
        FrameLayout cabeza = new FrameLayout(c);
        if (portada != null) {
            ImageView fondo = new ImageView(c);
            fondo.setImageBitmap(portada);
            fondo.setScaleType(ImageView.ScaleType.CENTER_CROP);
            cabeza.addView(fondo, new FrameLayout.LayoutParams(-1, -1));
            arriba.setBackground(e.degradado(c1 & 0x55FFFFFF, c2 & 0xEEFFFFFF, 0));   // velo para leer el nombre
        } else arriba.setBackground(e.degradado(c1, c2, 0));

        arriba.addView(e.texto("CeroSpam · llamada entrante", 13, 0xDDFFFFFF, false));
        arriba.addView(e.avatar(nombre, sospechoso, 76), e.caja(76, 76, 10));
        TextView t = e.texto(titulo, 28, Color.WHITE, true);
        t.setGravity(Gravity.CENTER);
        arriba.addView(t);
        if (!numero.isEmpty()) arriba.addView(e.texto(numero, 16, 0xDDFFFFFF, false));
        if (nota != null) arriba.addView(e.texto(nota, 13, 0xDDFFFFFF, false));
        cabeza.addView(arriba, new FrameLayout.LayoutParams(-1, -2));
        tarjeta.addView(cabeza, new LinearLayout.LayoutParams(-1, -2));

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
