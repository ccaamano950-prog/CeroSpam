package cl.cerospam.app;

import android.view.ViewGroup;
import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.AdSize;
import com.google.android.gms.ads.AdView;
import com.google.android.gms.ads.MobileAds;
import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.role.RoleManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.CallLog;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import static cl.cerospam.app.Estilo.*;

public class MainActivity extends Activity {
    private Estilo e;
    private LinearLayout pantalla, contenido, lista;
    private int pestana, filtro;
    private String busqueda = "", detalle, detalleNombre, borrador = "";
    private String miGrupo;
    private String borradorNombre, borradorNumero;
    private FrameLayout circuloFoto;
    private List<Familia.Integrante> integrantes = new ArrayList<>();
    private boolean familiaCargada, conCodigo;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        e = new Estilo(this);
        pantalla = e.columna();
        pantalla.setFitsSystemWindows(true);
        pantalla.setBackgroundColor(FONDO);
        setContentView(pantalla);
        recibir(getIntent());
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        recibir(i);
        dibujar();
    }

    /** Texto compartido desde otra app: va directo a Mensajes para revisarlo. */
    private void recibir(Intent i) {
        if (i == null || !Intent.ACTION_SEND.equals(i.getAction())) return;
        CharSequence t = i.getCharSequenceExtra(Intent.EXTRA_TEXT);
        if (t == null) return;
        borrador = t.toString();
        pestana = 1;
        detalle = null;
    }

    @Override
    protected void onResume() {
        super.onResume();
        dibujar();
        revisarMiNumero();
        Comunidad.enSegundoPlano(this);
        if (Familia.compartoCon(this) != null) {
            Familia.mostrarAviso(this);
            new Thread(() -> {
                try { Familia.compartir(this); } catch (Exception x) { /* sin conexión */ }
            }).start();
        }
    }

    @Override
    public void onBackPressed() {
        if (detalle != null) { detalle = null; dibujar(); }
        else if (pestana != 0) { pestana = 0; dibujar(); }
        else super.onBackPressed();
    }

    /** Guarda una copia achicada de la foto elegida. No necesita permisos. */
    @Override
    protected void onActivityResult(int codigo, int resultado, Intent datos) {
        super.onActivityResult(codigo, resultado, datos);
        if (resultado == RESULT_OK && datos != null && datos.getData() != null) {
            if (codigo == 5) respaldar(datos.getData());
            if (codigo == 6) restaurar(datos.getData());
            if (codigo == 7) bajarRespaldo(datos.getData());
        }
        if (codigo != 8 || resultado != RESULT_OK || datos == null || datos.getData() == null) return;
        try {
            Foto.guardar(this, getContentResolver(), datos.getData());
            pintarFoto();
            aviso(Perfil.registrado(this) ? "Toca Registrar para guardar tu foto" : "Foto lista");
        } catch (IOException | RuntimeException x) {
            aviso("No se pudo abrir esa imagen");
        }
    }

    private void pintarFoto() {
        if (circuloFoto == null) return;
        circuloFoto.removeAllViews();
        Bitmap b = Foto.mia(this);
        if (b != null) circuloFoto.addView(Foto.circulo(this, e, b, 104), new FrameLayout.LayoutParams(-1, -1));
        else {
            TextView mas = e.texto("＋", 40, GRIS, false);
            mas.setGravity(Gravity.CENTER);
            mas.setBackground(e.redondo(0xFFDDE4EA, 52));
            circuloFoto.addView(mas, new FrameLayout.LayoutParams(-1, -1));
        }
    }

    // ===== BIENVENIDA HABLADA: solo la primera vez, antes del registro =====
    private TextToSpeech saludo;
    private boolean saludado;

    private void bienvenida() {
        LinearLayout t = e.columna();
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        t.setPadding(e.dp(24), e.dp(24), e.dp(24), e.dp(28));
        t.setBackground(e.degradado(VERDE, NOCHE, 0));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.logo);
        logo.setBackground(e.redondo(Color.WHITE, 75));
        logo.setPadding(e.dp(6), e.dp(6), e.dp(6), e.dp(6));
        logo.setClipToOutline(true);
        t.addView(logo, e.caja(150, 150, 50));
        centrado(t, "Bienvenido a", 22, false, 26);
        centrado(t, "CeroSpam", 44, true, 0);
        centrado(t, "Por favor, regístrate y disfruta de la libertad que te mereces.", 19, false, 18);
        TextView otra = e.texto("🔊  Escuchar otra vez", 15, Color.WHITE, false);
        otra.setBackground(e.redondo(0x26FFFFFF, 24));
        otra.setPadding(e.dp(20), e.dp(10), e.dp(20), e.dp(10));
        otra.setOnClickListener(v -> saludar());
        LinearLayout.LayoutParams po = new LinearLayout.LayoutParams(-2, -2);
        po.setMargins(0, e.dp(28), 0, e.dp(28));
        t.addView(otra, po);
        t.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1));   // empuja el botón abajo
        Button seguir = boton("Registrarme", () -> {
            Datos.prefs(this).edit().putBoolean("bienvenida_vista", true).apply();
            callar();
            dibujar();
        });
        seguir.setBackground(e.redondo(Color.WHITE, 16));
        seguir.setTextColor(VERDE);
        seguir.setTextSize(18);
        t.addView(seguir, new LinearLayout.LayoutParams(-1, e.dp(56)));
        ScrollView s = new ScrollView(this);
        s.setFillViewport(true);
        s.addView(t);
        pantalla.addView(s, new LinearLayout.LayoutParams(-1, -1));
        if (!saludado) {
            saludado = true;
            saludar();
        }
    }

    private void centrado(LinearLayout donde, String texto, int tam, boolean negrita, int arriba) {
        TextView v = e.texto(texto, tam, Color.WHITE, negrita);
        v.setGravity(Gravity.CENTER);
        v.setPadding(0, e.dp(arriba), 0, 0);
        donde.addView(v, new LinearLayout.LayoutParams(-1, -2));
    }

    private void saludar() {
        callar();
        saludo = new TextToSpeech(this, estado -> {
            if (estado != TextToSpeech.SUCCESS || saludo == null) return;
            saludo.setLanguage(new Locale("es", "CL"));
            saludo.speak("Bienvenido a Cero Spam. Por favor, regístrate y disfruta de la libertad que te mereces.",
                    TextToSpeech.QUEUE_FLUSH, null, "bienvenida");
        });
    }

    private void callar() {
        if (saludo != null) { saludo.shutdown(); saludo = null; }
    }

    @Override
    protected void onStop() {
        callar();
        super.onStop();
    }

    // ===== PRIMER PASO: MI NOMBRE Y NÚMERO =====
    private void registro() {
        ScrollView s = new ScrollView(this);
        LinearLayout t = e.columna();
        t.setPadding(e.dp(24), e.dp(48), e.dp(24), e.dp(24));
        formularioRegistro(t);
        t.addView(boton("Ahora no", () -> {
            Datos.prefs(this).edit().putBoolean("sin_registro", true).apply();
            dibujar();
        }), margen());
        s.addView(t);
        pantalla.addView(s);
    }

    private void formularioRegistro(LinearLayout t) {
        t.addView(e.texto("Registra tu número", 22, TEXTO, true));
        circuloFoto = new FrameLayout(this);
        circuloFoto.setContentDescription("Subir tu foto");
        LinearLayout.LayoutParams centrado = e.caja(104, 104, 10);
        centrado.gravity = Gravity.CENTER_HORIZONTAL;
        t.addView(circuloFoto, centrado);
        pintarFoto();
        TextView pie = e.texto("Subir tu foto (opcional)", 13, GRIS, false);
        pie.setGravity(Gravity.CENTER);
        t.addView(pie, new LinearLayout.LayoutParams(-1, -2));
        EditText nombre = campo(t, "Tu nombre", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        nombre.setText(borradorNombre != null ? borradorNombre : Datos.prefs(this).getString("nombre", ""));
        // La bandera sigue al prefijo escrito; no abre ninguna lista
        LinearLayout linea = new LinearLayout(this);
        linea.setGravity(Gravity.CENTER_VERTICAL);
        TextView bandera = e.texto("", 26, TEXTO, false);
        bandera.setPadding(e.dp(4), 0, e.dp(10), 0);
        linea.addView(bandera);
        EditText numero = new EditText(this);
        numero.setHint("Tu número");
        numero.setInputType(InputType.TYPE_CLASS_PHONE);
        linea.addView(numero, e.parte());
        t.addView(linea);
        prefijoFijo(numero, bandera, borradorNumero != null ? borradorNumero : Datos.prefs(this).getString("numero", ""));
        circuloFoto.setOnClickListener(v -> {
            borradorNombre = nombre.getText().toString();   // la pantalla se redibuja al volver de la galería
            borradorNumero = numero.getText().toString();
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), 8);
        });
        t.addView(boton("Registrar", () -> {
            String n = nombre.getText().toString().trim();
            String num = Reglas.normalizar(numero.getText().toString(), Datos.codigoPais(this));
            if (n.length() < 2 || n.length() > 40 || !num.matches("\\+[0-9]{8,15}")) {
                aviso("Escribe tu nombre y un número válido");
                return;
            }
            borradorNombre = borradorNumero = null;
            String iso = Paises.deNumero(num, Datos.pais(this));
            if (iso != null) Datos.prefs(this).edit().putString("pais", iso).apply();
            enLaNube(() -> {
                String falta = Perfil.registrar(this, num, n);
                if (falta != null) runOnUiThread(() -> explicar("Tu foto", falta));
            }, "Listo, quedaste registrado");
        }), margen());
        t.addView(e.texto("Tu nombre y tu foto los verá quien reciba tu llamada. No necesitas correo.", 13, GRIS, false));
    }

    /** El campo siempre empieza con + y el código del país; nunca quedan dos prefijos. */
    private void prefijoFijo(EditText campo, TextView bandera, String inicial) {
        String codigo = Datos.codigoPais(this);
        campo.addTextChangedListener(new TextWatcher() {
            private String antes = codigo;
            private boolean cambiando;
            public void beforeTextChanged(CharSequence s, int x, int y, int z) {
                if (!cambiando) antes = s.toString().replaceAll("[^0-9+]", "");
            }
            public void onTextChanged(CharSequence s, int x, int y, int z) {}
            public void afterTextChanged(Editable s) {
                if (cambiando) return;
                String fijo = Reglas.fijarPrefijo(antes, s.toString(), codigo);
                if (!fijo.equals(s.toString().replaceAll("[^0-9+]", ""))) {
                    cambiando = true;
                    campo.setText(fijo);
                    campo.setSelection(campo.length());
                    cambiando = false;
                }
                String iso = Paises.deNumero(fijo, Datos.pais(MainActivity.this));
                bandera.setText(iso == null ? "🌐" : Paises.bandera(iso));
            }
        });
        campo.setText(inicial.isEmpty() ? codigo : Reglas.normalizar(inicial, codigo));
        campo.setSelection(campo.length());
    }

    // ===== APPS HERMANAS: se muestran una sola vez, al registrarse =====
    private void hermanas() {
        LinearLayout barra = e.columna();
        barra.setBackground(cabecera(VERDE, NOCHE));
        barra.setPadding(e.dp(20), e.dp(26), e.dp(20), e.dp(18));
        TextView titulo = e.texto("¡Ya estás registrado!", 22, Color.WHITE, true);
        titulo.setGravity(Gravity.CENTER);
        barra.addView(titulo);
        TextView sub = e.texto("Te invitamos a conocer estas apps hermanas que te pueden interesar", 14, Color.WHITE, false);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, e.dp(6), 0, 0);
        barra.addView(sub);
        pantalla.addView(barra, new LinearLayout.LayoutParams(-1, -2));

        ScrollView s = new ScrollView(this);
        LinearLayout t = e.columna();
        t.setPadding(e.dp(14), e.dp(6), e.dp(14), e.dp(14));
        hermana(t, R.drawable.app_tube, "Pulsar Tube", "Plataforma de videos: ver y crear contenido multimedia", "https://ccaamano950-prog.github.io/pulsar-tube/");
        hermana(t, R.drawable.app_wizzap, "Wizzap", "Mensajería", null);
        hermana(t, R.drawable.app_ai, "PULSAR AI", "Inteligencia artificial", "https://pulsar-ai-jxt6.onrender.com");
        hermana(t, R.drawable.app_tv, "Pulsar TV", "Televisión en vivo", null);
        s.addView(t);
        pantalla.addView(s, new LinearLayout.LayoutParams(-1, 0, 1));

        Button seguir = boton("Continuar a CeroSpam", () -> {
            Datos.prefs(this).edit().putBoolean("hermanas", false).putBoolean("hermanas_vistas", true).apply();
            dibujar();
        });
        seguir.setBackground(e.redondo(VERDE, 14));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(e.dp(14), e.dp(6), e.dp(14), e.dp(14));
        pantalla.addView(seguir, p);
    }

    /** Sin enlace todavía, el botón dice "Pronto" y no se puede tocar. */
    private void hermana(LinearLayout donde, int logo, String nombre, String que, String enlace) {
        LinearLayout f = tarjeta();
        f.setOrientation(LinearLayout.HORIZONTAL);
        f.setGravity(Gravity.CENTER_VERTICAL);
        f.setPadding(e.dp(12), e.dp(16), e.dp(12), e.dp(16));
        ImageView i = new ImageView(this);
        i.setImageResource(logo);
        i.setBackground(e.redondo(Color.WHITE, 14));
        i.setClipToOutline(true);
        f.addView(i, new LinearLayout.LayoutParams(e.dp(60), e.dp(60)));
        LinearLayout textos = e.columna();
        textos.setPadding(e.dp(12), 0, e.dp(8), 0);
        textos.addView(e.texto(nombre, 18, TEXTO, true));
        textos.addView(e.texto(que, 13, GRIS, false));
        f.addView(textos, e.parte());
        Button b = boton(enlace == null ? "Pronto" : "Abrir",
                () -> abrir(new Intent(Intent.ACTION_VIEW, Uri.parse(enlace))));
        if (enlace == null) {
            b.setEnabled(false);
            b.setBackground(e.redondo(0xFF9AA8B4, 14));
        }
        f.addView(b, new LinearLayout.LayoutParams(e.dp(84), -2));
        donde.addView(f, margen());
    }

    // ===== PANTALLA PRINCIPAL =====
    private void dibujar() {
        pantalla.removeAllViews();
        if (!Perfil.registrado(this) && !Datos.prefs(this).getBoolean("sin_registro", false)) {
            if (Datos.prefs(this).getBoolean("bienvenida_vista", false)) registro();
            else bienvenida();
            return;
        }
        if (Datos.prefs(this).getBoolean("hermanas", false)) { hermanas(); return; }
        if (detalle != null) { ficha(); return; }
        encabezado();
        FrameLayout centro = new FrameLayout(this);
        ScrollView s = new ScrollView(this);
        contenido = e.columna();
        contenido.setPadding(e.dp(14), e.dp(10), e.dp(14), e.dp(24));
        s.addView(contenido);
        centro.addView(s);
        if (pestana == 0) {
            llamadas();
            contenido.setPadding(e.dp(14), e.dp(10), e.dp(14), e.dp(100));
            FrameLayout marcar = new FrameLayout(this);
            marcar.setBackground(e.degradado(VERDE, NOCHE, 34));
            marcar.setElevation(e.dp(6));
            marcar.setContentDescription("Marcar un número");
            marcar.addView(e.icono(R.drawable.ic_teclado, Color.WHITE),
                    new FrameLayout.LayoutParams(e.dp(32), e.dp(32), Gravity.CENTER));
            marcar.setOnClickListener(v -> abrir(new Intent(Intent.ACTION_DIAL)));
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(e.dp(68), e.dp(68), Gravity.BOTTOM | Gravity.END);
            p.setMargins(0, 0, e.dp(18), e.dp(18));
            centro.addView(marcar, p);
        }
        else if (pestana == 1) mensajes();
        else if (pestana == 2) bloqueados();
        else if (pestana == 3) familia();
        else ajustes();
        pantalla.addView(centro, new LinearLayout.LayoutParams(-1, 0, 1));
        menu();
    }

    // ===== ANUNCIOS (de prueba: al tener cuenta de AdMob se cambian los dos ID) =====
    private static final String ANUNCIO_ID = "ca-app-pub-3940256099942544/6300978111";
    private final AdView[] publicidad = new AdView[4];

    /** Anuncio rotulado, separado de los botones. Nunca en el aviso de llamada entrante. */
    private void anuncio(LinearLayout donde, int hueco, AdSize medida) {
        if (Regalo.premium(this)) return;
        if (publicidad[hueco] == null) {
            MobileAds.initialize(this);
            publicidad[hueco] = new AdView(this);
            publicidad[hueco].setAdUnitId(ANUNCIO_ID);
            publicidad[hueco].setAdSize(medida);
            publicidad[hueco].loadAd(new AdRequest.Builder().build());
        } else if (publicidad[hueco].getParent() != null) {
            ((ViewGroup) publicidad[hueco].getParent()).removeView(publicidad[hueco]);
        }
        LinearLayout marco = e.columna();
        marco.setGravity(Gravity.CENTER_HORIZONTAL);
        marco.setPadding(0, e.dp(14), 0, e.dp(14));
        TextView rotulo = e.texto("ANUNCIO", 11, GRIS, false);
        rotulo.setPadding(0, 0, 0, e.dp(6));
        marco.addView(rotulo);
        marco.addView(publicidad[hueco], new LinearLayout.LayoutParams(-2, -2));
        donde.addView(marco, new LinearLayout.LayoutParams(-1, -2));
    }

    private GradientDrawable cabecera(int arriba, int abajo) {
        GradientDrawable g = e.degradado(arriba, abajo, 0);
        float r = e.dp(30);
        g.setCornerRadii(new float[]{0, 0, 0, 0, r, r, r, r});
        return g;
    }

    private void encabezado() {
        LinearLayout barra = e.columna();
        barra.setBackground(cabecera(VERDE, NOCHE));
        barra.setPadding(e.dp(18), e.dp(12), e.dp(18), e.dp(18));
        barra.setElevation(e.dp(3));

        LinearLayout fila = new LinearLayout(this);
        fila.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.logo);
        logo.setBackground(e.redondo(Color.WHITE, 23));
        logo.setPadding(e.dp(3), e.dp(3), e.dp(3), e.dp(3));
        logo.setClipToOutline(true);
        logo.setContentDescription("CeroSpam");
        fila.addView(logo, new LinearLayout.LayoutParams(e.dp(46), e.dp(46)));
        String[] titulos = {"CeroSpam", "Mensajes", "Bloqueados", "Familia y Planes", "Ajustes"};
        TextView t = e.texto(titulos[pestana], 21, Color.WHITE, true);
        t.setPadding(e.dp(12), 0, 0, 0);
        fila.addView(t, e.parte());
        // La bandera es la de tu número registrado: queda fija
        fila.addView(e.texto(Paises.bandera(Datos.pais(this)) + " " + Datos.codigoPais(this), 15, Color.WHITE, false));
        barra.addView(fila);

        if (pestana == 0) {
            LinearLayout cifras = new LinearLayout(this);
            cifras.setPadding(0, e.dp(14), 0, 0);
            boolean activo = getSystemService(RoleManager.class).isRoleHeld(RoleManager.ROLE_CALL_SCREENING);
            cifra(cifras, String.valueOf(Datos.prefs(this).getInt("total_bloqueadas", 0)), "bloqueadas");
            cifra(cifras, String.valueOf(Datos.reportados(this).size()), "reportadas");
            cifra(cifras, activo ? "✓" : "✕", activo ? "protegido" : "sin activar");
            barra.addView(cifras);
        }
        pantalla.addView(barra, new LinearLayout.LayoutParams(-1, -2));

        if (pestana == 0) {
            EditText buscar = new EditText(this);
            buscar.setHint("🔍  Buscar contacto o número...");
            buscar.setText(busqueda);
            buscar.setTextSize(16);
            buscar.setSingleLine();
            buscar.setBackground(e.redondo(Color.WHITE, 24));
            buscar.setElevation(e.dp(2));
            buscar.setPadding(e.dp(18), e.dp(12), e.dp(18), e.dp(12));
            buscar.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                public void onTextChanged(CharSequence s, int a, int b, int c) {}
                public void afterTextChanged(Editable s) { busqueda = s.toString(); recientes(); }
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
            p.setMargins(e.dp(16), e.dp(12), e.dp(16), 0);
            pantalla.addView(buscar, p);
        }
    }

    private void cifra(LinearLayout donde, String valor, String nombre) {
        LinearLayout c = e.columna();
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setBackground(e.redondo(0x29FFFFFF, 16));
        c.setPadding(0, e.dp(8), 0, e.dp(8));
        c.addView(e.texto(valor, 20, Color.WHITE, true));
        c.addView(e.texto(nombre, 12, 0xDDFFFFFF, false));
        LinearLayout.LayoutParams p = e.parte();
        p.setMargins(e.dp(4), 0, e.dp(4), 0);
        donde.addView(c, p);
    }

    private void menu() {
        LinearLayout menu = new LinearLayout(this);
        menu.setBackgroundColor(Color.WHITE);
        menu.setElevation(e.dp(8));
        String[] nombres = {"Llamadas", "Mensajes", "Bloqueados", "Familia", "Ajustes"};
        int[] iconos = {R.drawable.ic_telefono, R.drawable.ic_mensaje, R.drawable.ic_bloqueo, R.drawable.ic_familia, R.drawable.ic_ajustes};
        for (int i = 0; i < nombres.length; i++) {
            final int n = i;
            boolean si = i == pestana;
            LinearLayout col = e.columna();
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            col.setPadding(0, e.dp(10), 0, e.dp(8));
            col.addView(e.icono(iconos[i], si ? VERDE : GRIS), new LinearLayout.LayoutParams(e.dp(24), e.dp(24)));
            col.addView(e.texto(nombres[i], 12, si ? VERDE : GRIS, si));
            col.setOnClickListener(v -> { pestana = n; dibujar(); });
            menu.addView(col, e.parte());
        }
        pantalla.addView(menu);
    }

    // ===== LLAMADAS: activar la protección, filtros y recientes =====
    private void llamadas() {
        RoleManager roles = getSystemService(RoleManager.class);
        if (!roles.isRoleHeld(RoleManager.ROLE_CALL_SCREENING))
            activar("Activar bloqueo de llamadas", () ->
                    startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING), 1));
        if (!tiene(Manifest.permission.READ_CONTACTS) || !tiene(Manifest.permission.READ_PHONE_STATE)
                || !tiene(Manifest.permission.READ_CALL_LOG))
            activar("Activar aviso de quién llama", () -> requestPermissions(new String[]{
                    Manifest.permission.READ_CONTACTS, Manifest.permission.READ_PHONE_STATE,
                    Manifest.permission.READ_CALL_LOG}, 3));
        else if (!Settings.canDrawOverlays(this)) activar("Permitir el aviso en pantalla", () ->
                abrir(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))));

        if (Familia.compartoCon(this) != null) activar("Compartes tus llamadas recibidas con " + Familia.compartoCon(this),
                () -> { pestana = 3; dibujar(); });

        if (!Perfil.registrado(this)) activar("Registrar mi nombre y número",
                () -> { Datos.prefs(this).edit().remove("sin_registro").apply(); dibujar(); });

        LinearLayout chips = new LinearLayout(this);
        String[] nombres = {"Todos", "Perdidas", "Spam"};
        for (int i = 0; i < nombres.length; i++) {
            final int n = i;
            TextView t = e.texto(nombres[i], 14, i == filtro ? Color.WHITE : TEXTO, false);
            t.setBackground(e.redondo(i == filtro ? VERDE : Color.WHITE, 20));
            t.setPadding(e.dp(18), e.dp(8), e.dp(18), e.dp(8));
            t.setOnClickListener(v -> { filtro = n; dibujar(); });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
            p.setMargins(0, e.dp(4), e.dp(8), e.dp(8));
            chips.addView(t, p);
        }
        contenido.addView(chips);
        lista = e.columna();
        contenido.addView(lista);
        recientes();
    }

    private static final class Registro {
        String numero, nombre;
        int tipo, veces = 1;
        long fecha;
        boolean bloqueado;
    }

    private List<Registro> leer() {
        List<Registro> todo = new ArrayList<>();
        try (Cursor c = getContentResolver().query(CallLog.Calls.CONTENT_URI,
                new String[]{CallLog.Calls.NUMBER, CallLog.Calls.DATE, CallLog.Calls.TYPE},
                null, null, CallLog.Calls.DATE + " DESC")) {
            int leidas = 0;
            while (c != null && leidas++ < 200 && c.moveToNext()) {
                String numero = c.getString(0);
                if (numero == null || numero.isEmpty()) continue;
                if (Datos.oculto(this, numero, Aviso.contacto(this, numero) != null)) continue;
                Registro ultimo = todo.isEmpty() ? null : todo.get(todo.size() - 1);
                if (ultimo != null && ultimo.numero.equals(numero)) { ultimo.veces++; continue; }
                Registro r = new Registro();
                r.numero = numero;
                r.fecha = c.getLong(1);
                r.tipo = c.getInt(2);
                r.nombre = Aviso.contacto(this, numero);
                r.bloqueado = Datos.bloqueado(this, numero, r.nombre != null);
                todo.add(r);
            }
        }
        return todo;
    }

    private void recientes() {
        if (lista == null) return;
        lista.removeAllViews();
        if (!busqueda.trim().isEmpty()) contactos(busqueda.trim());
        if (!tiene(Manifest.permission.READ_CALL_LOG)) {
            lista.addView(vacio("Activa el aviso para ver aquí tus llamadas."));
            return;
        }
        String q = busqueda.trim().toLowerCase(Locale.ROOT);
        LinearLayout tarjeta = tarjeta();
        int filas = 0;
        for (Registro r : leer()) {
            boolean perdida = r.tipo == CallLog.Calls.MISSED_TYPE;
            if (filtro == 1 && !perdida || filtro == 2 && !r.bloqueado) continue;
            if (!q.isEmpty() && !r.numero.contains(q)
                    && (r.nombre == null || !r.nombre.toLowerCase(Locale.ROOT).contains(q))) continue;
            String titulo = (r.nombre != null ? r.nombre : r.numero) + (r.veces > 1 ? "  (" + r.veces + ")" : "");
            String tipo = r.bloqueado ? "⊘ Bloqueado" : perdida ? "↙ Perdida"
                    : r.tipo == CallLog.Calls.OUTGOING_TYPE ? "↗ Saliente"
                    : r.tipo == CallLog.Calls.INCOMING_TYPE ? "↙ Entrante" : "⊘ Rechazada";
            View v = fila(r.nombre, r.bloqueado, titulo, tipo + "  •  " + fecha(r.fecha),
                    r.bloqueado || perdida ? ROJO : GRIS, R.drawable.ic_telefono,
                    () -> llamar(r.numero), () -> verFicha(r.numero, r.nombre));
            boolean mal = r.bloqueado || r.nombre == null;
            TextView chip = e.texto(r.bloqueado ? "Spam" : r.nombre != null ? "Identificado" : "Desconocido",
                    11, mal ? ROJO : VERDE, false);
            chip.setBackground(e.redondo(mal ? 0x22D93636 : 0x220B8F5A, 10));
            chip.setPadding(e.dp(8), e.dp(3), e.dp(8), e.dp(3));
            ((LinearLayout) v).addView(chip, 2);
            tarjeta.addView(v);
            if (++filas == 4) anuncio(tarjeta, 0, AdSize.BANNER);
        }
        if (filas > 0 && filas < 4) anuncio(tarjeta, 0, AdSize.BANNER);
        if (tarjeta.getChildCount() == 0) lista.addView(vacio("No hay llamadas para mostrar."));
        else lista.addView(tarjeta, margen());
    }

    // ===== BUSCAR CONTACTO (por nombre o número) =====
    private void contactos(String q) {
        if (!tiene(Manifest.permission.READ_CONTACTS)) {
            lista.addView(boton("Permitir buscar en tus contactos", () ->
                    requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, 3)), margen());
            return;
        }
        LinearLayout tarjeta = tarjeta();
        Set<String> vistos = new HashSet<>();
        Uri u = Uri.withAppendedPath(ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI, Uri.encode(q));
        try (Cursor c = getContentResolver().query(u, new String[]{
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER}, null, null,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE LOCALIZED")) {
            while (c != null && tarjeta.getChildCount() < 40 && c.moveToNext()) {
                String nombre = c.getString(0), numero = c.getString(1);
                if (numero == null || !vistos.add(Reglas.normalizar(numero, Datos.codigoPais(this)))) continue;
                String titulo = nombre != null ? nombre : numero;
                tarjeta.addView(fila(titulo, Datos.bloqueado(this, numero, true), titulo, numero, GRIS,
                        R.drawable.ic_telefono, () -> llamar(numero), () -> verFicha(numero, titulo)));
            }
        }
        lista.addView(e.texto("Contactos", 16, TEXTO, true));
        lista.addView(tarjeta.getChildCount() == 0 ? vacio("No hay contactos con ese nombre o número.") : tarjeta, margen());
        lista.addView(e.texto("Llamadas", 16, TEXTO, true));
    }

    // ===== FICHA DE UN NÚMERO =====
    private void verFicha(String numero, String nombre) {
        detalle = numero;
        detalleNombre = nombre;
        dibujar();
    }

    private void ficha() {
        String numero = detalle, nombre = detalleNombre;
        boolean bloqueado = Datos.bloqueado(this, numero, nombre != null);
        String motivo = Datos.motivo(this, numero);
        ScrollView s = new ScrollView(this);
        LinearLayout col = e.columna();
        s.addView(col);

        LinearLayout arriba = e.columna();
        arriba.setGravity(Gravity.CENTER_HORIZONTAL);
        arriba.setPadding(e.dp(20), e.dp(12), e.dp(20), e.dp(28));
        arriba.setBackground(cabecera(bloqueado ? ROJO : VERDE, bloqueado ? 0xFF5C1010 : NOCHE));
        ImageView atras = e.icono(R.drawable.ic_atras, Color.WHITE);
        atras.setPadding(0, e.dp(6), e.dp(16), e.dp(6));
        atras.setOnClickListener(v -> onBackPressed());
        LinearLayout barra = new LinearLayout(this);
        barra.addView(atras, new LinearLayout.LayoutParams(e.dp(42), e.dp(40)));
        arriba.addView(barra, new LinearLayout.LayoutParams(-1, -2));
        arriba.addView(e.avatar(nombre, bloqueado, 100), e.caja(100, 100, 4));
        TextView t = e.texto(nombre != null ? nombre : numero, 28, Color.WHITE, true);
        t.setGravity(Gravity.CENTER);
        arriba.addView(t);
        arriba.addView(e.texto(bloqueado ? (motivo != null ? "Reportado por ti: " + motivo : "Bloqueado")
                : nombre != null ? "En tus contactos" : "Número desconocido", 14, 0xDDFFFFFF, false));
        col.addView(arriba);

        LinearLayout acciones = new LinearLayout(this);
        acciones.setPadding(e.dp(8), e.dp(16), e.dp(8), e.dp(16));
        acciones.setBackgroundColor(Color.WHITE);
        acciones.addView(e.accion(R.drawable.ic_telefono, "Llamar", VERDE, () -> llamar(numero)), e.parte());
        acciones.addView(e.accion(R.drawable.ic_mensaje, "Mensaje", 0xFF1D5FA8, () -> escribir(numero)), e.parte());
        if (nombre == null) acciones.addView(e.accion(R.drawable.ic_guardar, "Guardar", 0xFF6B4BB8, () ->
                abrir(new Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI)
                        .putExtra(ContactsContract.Intents.Insert.PHONE, numero))), e.parte());
        if (motivo == null) acciones.addView(e.accion(R.drawable.ic_reportar, "Reportar", 0xFFC76A00,
                () -> reportar(numero)), e.parte());
        acciones.addView(e.accion(bloqueado ? R.drawable.ic_listo : R.drawable.ic_bloqueo,
                bloqueado ? "Desbloquear" : "Bloquear", bloqueado ? VERDE : ROJO, () -> {
                    if (bloqueado) Datos.desbloquear(this, numero);
                    else { preguntarBloqueo(numero); return; }
                    dibujar();
                }), e.parte());
        col.addView(acciones);
        if (bloqueado || motivo != null) {
            LinearLayout.LayoutParams q = margen();
            q.setMargins(e.dp(16), e.dp(12), e.dp(16), 0);
            col.addView(boton("No es spam: agregar nombre", () -> noEsSpam(numero)), q);
        }

        LinearLayout datos = tarjeta();
        datos.setPadding(e.dp(16), e.dp(14), e.dp(16), e.dp(14));
        datos.addView(e.texto(numero, 18, TEXTO, false));
        datos.addView(e.texto("Teléfono", 13, GRIS, false));
        LinearLayout.LayoutParams p = margen();
        p.setMargins(e.dp(16), e.dp(16), e.dp(16), e.dp(16));
        col.addView(datos, p);
        pantalla.addView(s, new LinearLayout.LayoutParams(-1, -1));
    }

    /** Persona conocida: se bloquea solo para mí. Spam: además avisa a todos. */
    private void preguntarBloqueo(String numero) {
        String[] opciones = {"Es una persona (solo para mí)", "Es spam (avisar a todos)"};
        new AlertDialog.Builder(this).setTitle("¿A quién bloqueas?")
                .setItems(opciones, (d, i) -> {
                    if (i == 1) { reportar(numero); return; }
                    Datos.bloquearSoloAqui(this, numero);
                    aviso("Bloqueaste a una persona. Solo para ti");
                    dibujar();
                })
                .setNegativeButton("Cancelar", null).show();
    }

    private void reportar(String numero) {
        if (Comunidad.moderador(this)) { reportado(numero, "Spam"); return; }
        String[] motivos = {"Cobranza", "Estafa", "Publicidad o ventas", "Otro spam"};
        new AlertDialog.Builder(this).setTitle("¿Qué tipo de spam es?")
                .setItems(motivos, (d, i) -> {
                    if (i == 0) pedirEmpresa(numero);
                    else reportado(numero, motivos[i]);
                })
                .setNegativeButton("Cancelar", null).show();
    }

    private void pedirEmpresa(String numero) {
        LinearLayout f = e.columna();
        f.setPadding(e.dp(20), e.dp(8), e.dp(20), 0);
        EditText nombre = campo(f, "Ej: Autofin (opcional)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        new AlertDialog.Builder(this).setTitle("¿Quién está cobrando?").setView(f)
                .setPositiveButton("Reportar", (d, w) -> {
                    String n = nombre.getText().toString().trim();
                    reportado(numero, n.isEmpty() ? "Cobranza" : "Cobranza · " + n);
                })
                .setNegativeButton("Cancelar", null).show();
    }

    private void reportado(String numero, String motivo) {
        Datos.reportar(this, numero, motivo);
        aviso("Bloqueaste spam: " + motivo);
        dibujar();
    }

    /** Lo desbloquea, retira mi reporte y abre la ficha de contacto para ponerle nombre. */
    private void noEsSpam(String numero) {
        Datos.desbloquear(this, numero);
        abrir(new Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI)
                .putExtra(ContactsContract.Intents.Insert.PHONE, numero));
    }

    // ===== MENSAJES: escribir, revisar y reportar (sin leer tus SMS) =====
    private void mensajes() {
        LinearLayout revisar = tarjeta();
        revisar.setPadding(e.dp(16), e.dp(16), e.dp(16), e.dp(16));
        revisar.addView(e.texto("¿Tienes un mensaje sospechoso?", 19, TEXTO, true));
        revisar.addView(e.texto("Pega aquí el SMS o texto sospechoso para analizar fraudes.", 13, GRIS, false));
        EditText texto = cuadro(revisar, "Pegar mensaje sospechoso aquí...",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        texto.setMinLines(5);
        texto.setGravity(Gravity.TOP);
        texto.setText(borrador);
        String codigo = Datos.codigoPais(this), valido = codigo.equals("+56") ? "celular +569" : "número " + codigo;
        EditText de = cuadro(revisar, "Quién lo envió, ej: " + (codigo.equals("+56") ? "+569..." : codigo + "..."),
                InputType.TYPE_CLASS_PHONE);
        TextView resultado = e.texto("", 15, TEXTO, true);
        revisar.addView(boton("Revisar mensaje", () -> {
            borrador = texto.getText().toString();
            String remitente = de.getText().toString().trim();
            if (Aviso.contacto(this, remitente) == null && Reglas.remitenteSpam(remitente, codigo)) {
                Datos.bloquearAutomatico(this, remitente);
                resultado.setTextColor(ROJO);
                resultado.setText("⛔ SPAM: no viene de un " + valido + ". Quedó bloqueado en CeroSpam. "
                        + "No abras el enlace. Para no recibir más SMS, bloquéalo también en tu app de Mensajes.");
                return;
            }
            boolean malo = Reglas.textoSospechoso(borrador);
            resultado.setTextColor(malo ? ROJO : GRIS);
            resultado.setText(malo ? "⚠ Parece una estafa. No abras el enlace."
                    : "No encontré señales claras. Igual no des claves ni dinero.");
        }), margen());
        revisar.addView(resultado);
        Button reportar = boton("REPORTAR Y BLOQUEAR A TODOS", () -> {
            String n = de.getText().toString().replaceAll("[^0-9+]", "");
            if (n.length() < 4) aviso("Escribe el número que lo envió");
            else reportar(n);
        });
        reportar.setBackground(e.redondo(ROJO, 14));
        revisar.addView(reportar, margen());
        revisar.addView(e.texto(Comunidad.moderador(this) ? "Eres moderador: tu reporte bloquea para todos al instante."
                : "Se bloquea para todos cuando 3 personas con cuenta lo reportan.", 12, GRIS, false));
        revisar.addView(e.texto("Un SMS que no venga de un " + valido + " se marca como spam. Ojo: algunos bancos "
                + "envían sus claves desde números cortos.", 12, GRIS, false));
        contenido.addView(revisar, margen());
        anuncio(contenido, 1, AdSize.LARGE_BANNER);
    }

    // ===== BLOQUEADOS: solo lo que bloqueaste tú (o el administrador de tu grupo) =====
    private void bloqueados() {
        TextView info = e.texto("Para bloquear: toca «Bloquear» cuando te llamen o desde el historial.", 14, VERDE, false);
        info.setBackground(e.redondo(0x1F0B8F5A, 14));
        info.setPadding(e.dp(14), e.dp(12), e.dp(14), e.dp(12));
        contenido.addView(info, margen());

        Set<String> mios = Datos.reportados(this), propios = Datos.propios(this), grupo = Datos.familiaBloqueados(this);
        propios.removeAll(mios);
        if (!mios.isEmpty()) {
            titulo("Reportados por ti");
            LinearLayout t = tarjeta();
            for (String n : mios) bloqueado(t, n, "Permanente  •  " + Datos.motivo(this, n), () -> desbloquear(n));
            contenido.addView(t, margen());
        }
        if (!propios.isEmpty()) {
            titulo("Bloqueados por ti");
            LinearLayout t = tarjeta();
            for (String n : propios) bloqueado(t, n, "Solo para ti", () -> desbloquear(n));
            contenido.addView(t, margen());
        }
        if (!grupo.isEmpty()) {
            titulo("Bloqueados por tu grupo");
            LinearLayout t = tarjeta();
            for (String n : grupo) bloqueado(t, n, "Solo el administrador puede desbloquearlo", null);
            contenido.addView(t, margen());
        }
        if (mios.isEmpty() && propios.isEmpty() && grupo.isEmpty()) contenido.addView(vacio("No has bloqueado a nadie."));
        anuncio(contenido, 2, AdSize.MEDIUM_RECTANGLE);
    }

    private void bloqueado(LinearLayout donde, String numero, String detalle, Runnable desbloquear) {
        String nombre = Aviso.contacto(this, numero);
        LinearLayout f = (LinearLayout) fila(nombre, nombre == null, nombre != null ? nombre : numero,
                nombre != null ? numero + "  •  " + detalle : detalle, GRIS, R.drawable.ic_listo, () -> {},
                () -> verFicha(numero, nombre));
        f.removeViewAt(f.getChildCount() - 1);
        if (desbloquear != null) {
            TextView b = e.texto("Desbloquear", 13, VERDE, true);
            b.setBackground(e.redondo(0x1F0B8F5A, 14));
            b.setPadding(e.dp(12), e.dp(8), e.dp(12), e.dp(8));
            b.setOnClickListener(v -> desbloquear.run());
            f.addView(b);
        }
        donde.addView(f);
    }

    /** Campo de texto con borde. */
    private EditText cuadro(LinearLayout donde, String pista, int tipo) {
        EditText c = new EditText(this);
        c.setHint(pista);
        c.setInputType(tipo);
        c.setTextSize(15);
        android.graphics.drawable.GradientDrawable borde = e.redondo(Color.WHITE, 8);
        borde.setStroke(e.dp(1), 0xFFC5CED6);
        c.setBackground(borde);
        c.setPadding(e.dp(12), e.dp(12), e.dp(12), e.dp(12));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(0, e.dp(10), 0, 0);
        donde.addView(c, p);
        return c;
    }

    private void desbloquear(String n) {
        new AlertDialog.Builder(this).setTitle("¿Desbloquear " + n + "?")
                .setPositiveButton("Desbloquear", (d, i) -> { Datos.desbloquear(this, n); dibujar(); })
                .setNegativeButton("Cancelar", null).show();
    }

    // ===== AJUSTES: ayuda, registro, cuenta y opciones =====
    private void ajustes() {
        ayuda();
        LinearLayout yo = tarjeta();
        yo.setPadding(e.dp(16), e.dp(14), e.dp(16), e.dp(14));
        formularioRegistro(yo);
        contenido.addView(yo, margen());
        cuenta();
        LinearLayout opciones = tarjeta();
        opciones.setPadding(e.dp(16), e.dp(6), e.dp(16), e.dp(6));
        interruptor(opciones, "Decir quién llama en voz alta", "voz", true);
        interruptor(opciones, "Anti-bot (suena y corta)", "antibot", true);
        interruptor(opciones, "Bloquear números extranjeros", "extranjeros", false);
        interruptor(opciones, "Bloquear números ocultos", "ocultos", false);
        contenido.addView(opciones, margen());

        LinearLayout respaldo = tarjeta();
        respaldo.setPadding(e.dp(16), e.dp(14), e.dp(16), e.dp(14));
        respaldo.addView(e.texto("Respaldo de contactos", 17, TEXTO, true));
        respaldo.addView(e.texto("Guárdalo en Google Drive, no solo en el teléfono: si te lo roban, "
                + "lo recuperas desde el nuevo. Repítelo cuando agregues contactos.", 13, GRIS, false));
        respaldo.addView(boton("Guardar respaldo", this::pedirRespaldo), margen());
        respaldo.addView(boton("Recuperar contactos", () -> startActivityForResult(
                new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 6)), margen());
        contenido.addView(respaldo, margen());
        planes();
    }

    // ===== ¿NECESITAS AYUDA? =====
    private void ayuda() {
        LinearLayout t = caja("¿Necesitas ayuda?");
        t.addView(e.texto("Servicios y precios", 15, TEXTO, true));
        String[][] precios = {{"Bloqueo y aviso de llamadas", "Por definir"}, {"Sin anuncios", "$1.250 al mes"},
                {"Recuperar contactos", "$490 al mes"}, {"Familia 1 a 5", "$990 al mes"},
                {"Familia 6 a 10", "$1.490 al mes"}, {"Familia 11 a 30", "$2.490 al mes"}};
        for (String[] p : precios) {
            LinearLayout fila = new LinearLayout(this);
            fila.setPadding(0, e.dp(6), 0, e.dp(6));
            fila.addView(e.texto(p[0], 14, TEXTO, false), e.parte());
            fila.addView(e.texto(p[1], 14, TEXTO, true));
            t.addView(fila);
        }
        t.addView(e.texto("Precios de lanzamiento. Todavía no se hacen cobros.", 12, GRIS, false));
        t.addView(boton("Desbloquear un número", this::desbloquearNumero), margen());
        t.addView(boton("Ayuda con un servicio", this::ayudaServicio), margen());
        t.addView(boton("Recuperar mis contactos", this::recuperarContactos), margen());
        t.addView(boton("Activar código promocional", this::pedirCodigo), margen());
        t.addView(boton("Darme de baja", () -> explicar("Darme de baja",
                "No tienes ningún cobro activo.")), margen());
        Button eliminar = boton("Eliminar mi cuenta", () -> new AlertDialog.Builder(this)
                .setTitle("¿Eliminar tu cuenta?")
                .setMessage("Se borran tu correo, tu respaldo de contactos, tu grupo familiar, tus reportes, tu nombre "
                        + "y foto registrados y tus bloqueos en este teléfono. Los contactos del teléfono no se tocan. "
                        + "Si apelaste un número, ese registro se conserva. No se puede deshacer.")
                .setPositiveButton("Eliminar", (d, w) -> eliminarCuenta())
                .setNegativeButton("Cancelar", null).show());
        eliminar.setBackground(e.redondo(ROJO, 14));
        t.addView(eliminar, margen());
        contenido.addView(t, margen());
    }

    private void desbloquearNumero() {
        LinearLayout f = e.columna();
        f.setPadding(e.dp(20), e.dp(8), e.dp(20), 0);
        f.addView(e.texto("✔ Se puede desbloquear: los números que bloqueaste o reportaste tú.\n\n"
                + "✖ No se recuperan: prefijos bloqueados automáticamente, como +56 600, y números con 3 reportes de spam.",
                14, TEXTO, false));
        EditText numero = campo(f, "Número con su prefijo", InputType.TYPE_CLASS_PHONE);
        numero.setText(Datos.codigoPais(this));
        new AlertDialog.Builder(this).setTitle("Desbloquear un número").setView(f)
                .setPositiveButton("Desbloquear", (d, w) -> {
                    String n = Reglas.normalizar(numero.getText().toString(), Datos.codigoPais(this));
                    boolean mio = Datos.propios(this).contains(n) || Datos.reportados(this).contains(n);
                    if (Comunidad.numeros(this).contains(n)
                            || !mio && Reglas.coincide(n, Datos.codigoPais(this), Arrays.asList(Reglas.DE_FABRICA)))
                        explicar("No se puede", "Ese número está bloqueado automáticamente como spam.");
                    else if (Datos.deFamilia(this, n))
                        explicar("No se puede", "Lo bloqueó el administrador de tu grupo.");
                    else if (mio || Datos.bloqueado(this, n, false)) {
                        Datos.desbloquear(this, n);
                        aviso("Número desbloqueado");
                        dibujar();
                    } else aviso("Ese número no lo tienes bloqueado");
                })
                .setNegativeButton("Cancelar", null).show();
    }

    private void recuperarContactos() {
        String[] formas = {"Bajar mi respaldo de la nube", "Enviar mi lista de contactos a mi correo"};
        new AlertDialog.Builder(this).setTitle("Recuperar mis contactos")
                .setItems(formas, (d, i) -> {
                    if (i == 1) enviarContactos();
                    else if (Nube.correo(this) == null) aviso("Primero entra con tu cuenta, en Ajustes");
                    else startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE).setType("text/x-vcard")
                            .putExtra(Intent.EXTRA_TITLE, "contactos-recuperados.vcf"), 7);
                })
                .setNegativeButton("Cancelar", null).show();
    }

    private void explicar(String titulo, String texto) {
        new AlertDialog.Builder(this).setTitle(titulo).setMessage(texto).setPositiveButton("Cerrar", null).show();
    }

    private void ayudaServicio() {
        String[] temas = {"Bloquear un número", "No suena la voz", "Crear mi cuenta", "Recuperar contactos", "Grupo familiar"};
        String[] pasos = {
            "1. En Llamadas toca el número.\n2. Toca Bloquear o Reportar.\n3. También puedes hacerlo cuando te están llamando.",
            "1. Pon el teléfono con sonido.\n2. Sube el volumen multimedia.\n3. En Llamadas, activa los botones que aparezcan arriba.",
            "1. En Ajustes escribe tu número, correo y contraseña.\n2. Toca Crear cuenta.\n3. Abre el enlace del correo (revisa spam).\n4. Toca Entrar.",
            "1. Entra con tu correo en Ajustes.\n2. Toca Recuperar de la nube.\n3. Elige dónde guardar el archivo.\n4. Confirma la importación en Contactos.",
            "1. Abre Familia.\n2. Crea tu grupo.\n3. Agrega el número del integrante.\n4. Envíale el código por correo."};
        new AlertDialog.Builder(this).setTitle("¿Con qué necesitas ayuda?")
                .setItems(temas, (d, i) -> explicar(temas[i], pasos[i]))
                .setNegativeButton("Cancelar", null).show();
    }

    /** Abre el correo con la lista (nombre y número) lista para enviarla a tu propio correo. */
    private void enviarContactos() {
        if (!tiene(Manifest.permission.READ_CONTACTS)) {
            requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, 3);
            return;
        }
        StringBuilder lista = new StringBuilder();
        boolean cortada = false;
        try (Cursor c = getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, new String[]{
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER},
                null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE LOCALIZED")) {
            while (c != null && c.moveToNext()) {
                if (lista.length() > 30000) { cortada = true; break; }   // un correo más largo no se puede abrir
                lista.append(c.getString(0)).append(": ").append(c.getString(1)).append('\n');
            }
        }
        if (lista.length() == 0) { aviso("No hay contactos"); return; }
        if (cortada) {
            lista.append("\n(Lista incompleta: usa Guardar respaldo para tenerlos todos.)");
            aviso("Son muchos contactos: va solo una parte. Usa Guardar respaldo para todos");
        }
        correo(Nube.correo(this), "Mis contactos - CeroSpam", lista.toString());
    }

    private void eliminarCuenta() {
        aviso("Un momento…");
        new Thread(() -> {
            String resultado;
            try {
                boolean nombreBorrado = Cuenta.eliminar(this);
                resultado = nombreBorrado ? "Tu cuenta y tus datos fueron eliminados."
                        : "Tu cuenta fue eliminada. Tu nombre registrado no se pudo borrar porque se creó en una "
                        + "instalación anterior: pide que lo borren.";
            } catch (Exception x) {
                resultado = "No se pudo eliminar todo. Revisa tu conexión e inténtalo de nuevo.";
            }
            String r = resultado;
            runOnUiThread(() -> {
                miGrupo = null;
                integrantes = new ArrayList<>();
                familiaCargada = false;
                dibujar();
                explicar("Eliminar cuenta", r);
            });
        }).start();
    }

    // ===== PLANES Y PRECIOS (todavía no se cobra) =====
    private void planes() {
        titulo("Planes y precios");
        plan("Bloqueo y aviso de llamadas", "Por definir", "Bloquear, reportar y saber quién llama.");
        plan("Premium sin anuncios", "$12.000 al año", "O $1.250 al mes. Solo para tu cuenta.");
        plan("Recuperar contactos", "$490 al mes", "O $3.000 al año. US$0,50 al mes.");
        plan("Grupo familiar · 1 a 5", "$990 al mes", "O $8.000 al año. Con anuncios.");
        plan("Grupo familiar · 6 a 10", "$1.490 al mes", "O $12.000 al año. Con anuncios.");
        plan("Grupo familiar · 11 a 30", "$2.490 al mes", "O $20.000 al año. Con anuncios.");
        plan("Formas de pago", "Tarjeta", "Crédito o débito. Próximamente.");
        contenido.addView(boton("Activar código promocional", this::pedirCodigo), margen());
        contenido.addView(e.texto("Precios de lanzamiento por 6 meses (pueden extenderse a 12). Puedes pagar de 12 a 24 meses "
                + "por adelantado. Pesos chilenos. Por ahora no se cobra nada.", 13, GRIS, false));
    }

    // ===== CÓDIGOS DE REGALO =====
    private void pedirCodigo() {
        if (Nube.correo(this) == null) { aviso("Primero crea tu cuenta, en Ajustes"); return; }
        LinearLayout f = e.columna();
        f.setPadding(e.dp(20), e.dp(8), e.dp(20), 0);
        EditText codigo = campo(f, "Escribe tu código", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        new AlertDialog.Builder(this).setTitle("Activar código promocional").setView(f)
                .setPositiveButton("Activar", (d, w) -> {
                    String c = codigo.getText().toString().trim().toUpperCase().replaceAll("[^A-Z0-9-]", "");
                    if (c.length() < 6) { aviso("Ese código no es válido"); return; }
                    enLaNube(() -> Regalo.activar(this, c), "¡Código activado! Premium desbloqueado");
                })
                .setNegativeButton("Cancelar", null).show();
    }

    private void plan(String nombre, String precio, String detalle) {
        LinearLayout t = tarjeta();
        t.setPadding(e.dp(16), e.dp(12), e.dp(16), e.dp(12));
        t.addView(e.texto(nombre, 15, TEXTO, false));
        t.addView(e.texto(precio, 22, VERDE, true));
        t.addView(e.texto(detalle, 13, GRIS, false));
        contenido.addView(t, margen());
    }

    // ===== MI CUENTA: respaldo en la nube =====
    private void cuenta() {
        LinearLayout t = tarjeta();
        t.setPadding(e.dp(16), e.dp(14), e.dp(16), e.dp(14));
        t.addView(e.texto(Nube.correo(this) == null ? "Cuenta para compras" : "Mi cuenta CeroSpam", 17, TEXTO, true));
        String conectado = Nube.correo(this);
        if (conectado == null) {
            t.addView(e.texto("Solo la necesitas para recuperar contactos, el grupo familiar y reportar para todos.", 13, GRIS, false));
            EditText numero = campo(t, "Tu número, ej: +56 9 1234 5678", InputType.TYPE_CLASS_PHONE);
            numero.setText(Datos.prefs(this).getString("numero", ""));
            EditText correo = campo(t, "Correo", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
            EditText clave = campo(t, "Contraseña (mínimo 8)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            t.addView(boton("Entrar", () -> {
                String c = correo.getText().toString().trim(), k = clave.getText().toString();
                enLaNube(() -> Nube.entrar(this, c, k), "Sesión iniciada");
            }), margen());
            t.addView(boton("Crear cuenta", () -> {
                String c = correo.getText().toString().trim(), k = clave.getText().toString();
                String n = numero.getText().toString().replaceAll("[^0-9+]", "");
                if (!n.matches("\\+?[0-9]{8,15}") || !c.contains("@") || k.length() < 8) {
                    aviso("Completa tu número, un correo y una contraseña de 8 o más");
                    return;
                }
                Datos.prefs(this).edit().putString("numero", n).apply();
                enLaNube(() -> Nube.crear(c, k, n), "Revisa tu correo, abre el enlace y después toca Entrar");
            }), margen());
            t.addView(boton("Olvidé mi contraseña", () -> {
                String c = correo.getText().toString().trim();
                if (!c.contains("@")) { aviso("Escribe tu correo"); return; }
                enLaNube(() -> Nube.olvide(c), "Si la cuenta existe, te llegará un enlace");
            }), margen());
        } else {
            t.addView(e.texto(conectado, 14, GRIS, false));
            t.addView(boton("Guardar contactos en la nube", () -> new AlertDialog.Builder(this)
                    .setTitle("¿Reemplazar tu respaldo?")
                    .setMessage("Se guardarán los contactos de este teléfono. Si es un teléfono nuevo, recupera primero.")
                    .setPositiveButton("Guardar", (d, i) -> subirRespaldo())
                    .setNegativeButton("Cancelar", null).show()), margen());
            t.addView(boton("Recuperar de la nube", () -> startActivityForResult(
                    new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                            .setType("text/x-vcard").putExtra(Intent.EXTRA_TITLE, "contactos-recuperados.vcf"), 7)), margen());
            t.addView(boton("Cerrar sesión", () -> {
                if (Familia.compartoCon(this) != null) { aviso("Primero sal del grupo familiar"); return; }
                Nube.salir(this);
                miGrupo = null;
                integrantes.clear();
                familiaCargada = false;
                dibujar();
            }), margen());
        }
        contenido.addView(t, margen());
    }

    private interface Tarea { void hacer() throws IOException; }

    /** Internet nunca en el hilo principal. */
    private void enLaNube(Tarea tarea, String listo) {
        aviso("Un momento…");
        new Thread(() -> {
            String mensaje;
            try { tarea.hacer(); mensaje = listo; }
            catch (IOException x) { mensaje = x.getMessage() != null ? x.getMessage() : "Sin conexión"; }
            catch (RuntimeException x) { mensaje = "No se pudo completar"; }
            String m = mensaje;
            runOnUiThread(() -> {
                aviso(m);
                dibujar();
                if (m.equals("Sesión iniciada")) {
                    revisarMiNumero();
                    Comunidad.enSegundoPlano(this);
                }
            });
        }).start();
    }

    private void subirRespaldo() {
        if (!tiene(Manifest.permission.READ_CONTACTS)) {
            requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, 3);
            return;
        }
        enLaNube(() -> {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            int[] n = copiarContactos(o);
            if (n[0] == 0) throw new IOException("No hay contactos para guardar");
            if (n[1] > 0) throw new IOException("No se guardó: fallaron " + n[1] + " contactos");
            Nube.subir(this, o.toByteArray());
        }, "Contactos guardados en la nube");
    }

    private void bajarRespaldo(Uri destino) {
        enLaNube(() -> {
            byte[] datos = Nube.bajar(this);
            try (OutputStream o = getContentResolver().openOutputStream(destino, "wt")) { o.write(datos); }
            runOnUiThread(() -> restaurar(destino));
        }, "Respaldo descargado. Confirma la importación en Contactos.");
    }

    // ===== RESPALDO DE CONTACTOS: un archivo .vcf que tú eliges dónde guardar =====
    private void pedirRespaldo() {
        if (!tiene(Manifest.permission.READ_CONTACTS)) {
            requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, 3);
            return;
        }
        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("text/x-vcard").putExtra(Intent.EXTRA_TITLE, "contactos-cerospam.vcf"), 5);
    }

    private void respaldar(Uri destino) {
        try (OutputStream salida = getContentResolver().openOutputStream(destino, "wt")) {
            int[] n = copiarContactos(salida);
            aviso("Respaldo guardado: " + n[0] + " contactos" + (n[1] > 0 ? ". No se pudieron copiar " + n[1] : ""));
        } catch (IOException | RuntimeException x) {
            aviso("No se pudo guardar el respaldo");
        }
    }

    /** Escribe todos los contactos en formato .vcf. Devuelve {copiados, fallidos}. */
    private int[] copiarContactos(OutputStream salida) throws IOException {
        int[] n = {0, 0};
        try (Cursor c = getContentResolver().query(ContactsContract.Contacts.CONTENT_URI,
                new String[]{ContactsContract.Contacts.LOOKUP_KEY}, null, null, null)) {
            while (c != null && c.moveToNext()) {
                Uri uno = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_VCARD_URI, c.getString(0));
                try (InputStream entrada = getContentResolver().openInputStream(uno)) {
                    byte[] tramo = new byte[8192];
                    for (int leido; (leido = entrada.read(tramo)) > 0; ) salida.write(tramo, 0, leido);
                    n[0]++;
                } catch (IOException | RuntimeException x) {
                    n[1]++;
                }
            }
        }
        return n;
    }

    /** La app de contactos del teléfono importa el archivo. */
    private void restaurar(Uri archivo) {
        abrir(new Intent(Intent.ACTION_VIEW).setDataAndType(archivo, "text/x-vcard")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
    }

    // ===== ALERTA DE SPAM SOBRE MI PROPIO NÚMERO =====
    private boolean alertaAbierta;

    private void revisarMiNumero() {
        if (Nube.correo(this) == null || alertaAbierta) return;
        new Thread(() -> {
            try {
                int estado = Comunidad.miEstado(this);
                runOnUiThread(() -> alertar(estado));
            } catch (IOException | RuntimeException x) { /* sin conexión */ }
        }).start();
    }

    private void alertar(int estado) {
        if (isFinishing() || alertaAbierta) return;
        if (estado == Comunidad.DE_POR_VIDA) {
            Nube.salir(this);
            alertaAbierta = true;
            new AlertDialog.Builder(this).setTitle("⛔ Número bloqueado de por vida")
                    .setMessage("Después de la advertencia, este número volvió a ser reportado como spam. "
                            + "El número y la cuenta de este correo quedan bloqueados.")
                    .setPositiveButton("Entendido", null)
                    .setOnDismissListener(d -> { alertaAbierta = false; dibujar(); }).show();
            return;
        }
        if (estado != Comunidad.MARCADO) return;
        LinearLayout caja = e.columna();
        caja.setPadding(e.dp(20), e.dp(8), e.dp(20), 0);
        caja.addView(e.texto("Este SIM o número se encuentra en una base de datos y se detectó como spam.\n\n"
                + "Puedes pedir una sola segunda oportunidad. ADVERTENCIA: si lo vuelves a usar para spam y 3 personas "
                + "más lo reportan, el número y tu correo quedan bloqueados de por vida.", 15, TEXTO, false));
        EditText razon = campo(caja, "Explica por qué no es spam", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        CheckBox acepto = new CheckBox(this);
        acepto.setText("Declaro que no lo usaré para spam y acepto la advertencia");
        caja.addView(acepto);
        alertaAbierta = true;
        AlertDialog d = new AlertDialog.Builder(this).setTitle("⚠ Alerta de spam").setView(caja)
                .setPositiveButton("Registrar", null).setNegativeButton("Ahora no", null)
                .setOnDismissListener(x -> alertaAbierta = false).create();
        d.show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String t = razon.getText().toString().trim();
            if (t.length() < 15 || t.length() > 500 || !acepto.isChecked()) {
                aviso("Explica en al menos 15 letras y marca la casilla");
                return;
            }
            d.dismiss();
            enLaNube(() -> Comunidad.apelar(this, t), "Registrado. Tu número tiene una segunda oportunidad");
        });
    }

    // ===== FAMILIA: crear el grupo, invitar, ver llamadas o unirse =====
    private void familia() {
        boolean conCuenta = Nube.correo(this) != null;
        String comparto = conCuenta ? Familia.compartoCon(this) : null;
        LinearLayout mio = caja("Crear grupo familiar");
        if (!conCuenta) {
            mio.addView(e.texto("Primero crea tu cuenta con correo.", 13, GRIS, false));
            mio.addView(boton("Crear mi cuenta", () -> { pestana = 4; dibujar(); }), margen());
        } else if (!familiaCargada) {
            mio.addView(e.texto("Toca para crear o ver tu grupo.", 13, GRIS, false));
            mio.addView(boton("Crear o ver mi grupo", this::cargarFamilia), margen());
        } else if (miGrupo == null) {
            EditText nombre = campo(mio, "Nombre, ej: Familia Pérez", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
            mio.addView(boton("Crear grupo", () -> {
                String n = nombre.getText().toString().trim();
                if (n.isEmpty() || n.length() > 40) { aviso("Escribe un nombre de hasta 40 letras"); return; }
                enLaNube(() -> { Familia.crear(this, n); miGrupo = n; }, "Grupo creado");
            }), margen());
        } else {
            mio.addView(e.texto(miGrupo + " · " + integrantes.size() + " de " + Familia.MAXIMO, 14, GRIS, false));
            for (Familia.Integrante m : integrantes) mio.addView(fila(m.nombre, false, m.nombre, m.numero, GRIS,
                    R.drawable.ic_bloqueo, () -> confirmar("¿Quitar a " + m.nombre + " del grupo?", () -> enLaNube(() -> {
                        Familia.quitar(this, m.uid);
                        integrantes = Familia.integrantes(this);
                    }, "Integrante quitado")), () -> verLlamadas(m)));
            mio.addView(e.texto("Toca un nombre para ver sus llamadas y bloquear números.", 13, GRIS, false));
            mio.addView(boton("Actualizar", this::cargarFamilia), margen());
            EditText numero = campo(mio, "Número del integrante, ej: +56 9 1234 5678", InputType.TYPE_CLASS_PHONE);
            mio.addView(boton("Agregar integrante", () -> invitar(numero.getText().toString())), margen());
            mio.addView(boton("Eliminar grupo", () -> confirmar("¿Eliminar " + miGrupo + "?", () -> enLaNube(() -> {
                Familia.eliminar(this);
                miGrupo = null;
                integrantes = new ArrayList<>();
            }, "Grupo eliminado"))), margen());
        }
        contenido.addView(mio, margen());

        plan("1 a 5 integrantes", "$990 al mes", "O $8.000 al año.");
        plan("6 a 10 integrantes", "$1.490 al mes", "O $12.000 al año.");
        plan("11 a 30 integrantes", "$2.490 al mes", "O $20.000 al año.");
        contenido.addView(boton("Activar código promocional", this::pedirCodigo), margen());

        if (conCuenta && comparto != null) {
            LinearLayout unir = caja("Estás en " + comparto);
            unir.addView(e.texto("El administrador ve las llamadas que recibes (número, nombre guardado, fecha y si "
                    + "contestaste) y puede bloquear números en tu teléfono.", 14, GRIS, false));
            unir.addView(boton("Salir del grupo", () -> confirmar("¿Salir de " + comparto + "?",
                    () -> enLaNube(() -> Familia.salir(this), "Saliste del grupo"))), margen());
            contenido.addView(unir, margen());
        } else if (conCuenta && !conCodigo) {
            TextView tengo = e.texto("Tengo un código", 15, VERDE, true);
            tengo.setGravity(Gravity.CENTER);
            tengo.setPadding(0, e.dp(14), 0, e.dp(14));
            tengo.setOnClickListener(v -> { conCodigo = true; dibujar(); });
            contenido.addView(tengo, margen());
        } else if (conCuenta) {
            LinearLayout unir = caja("Tengo un código");
            EditText nombre = campo(unir, "Tu nombre", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
            nombre.setText(Datos.prefs(this).getString("nombre", ""));
            EditText numero = campo(unir, "Tu número", InputType.TYPE_CLASS_PHONE);
            numero.setText(Datos.prefs(this).getString("numero", ""));
            EditText codigo = campo(unir, "Código que te enviaron", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
            unir.addView(boton("Revisar invitación", () -> unirme(nombre.getText().toString().trim(),
                    numero.getText().toString(), codigo.getText().toString())), margen());
            contenido.addView(unir, margen());
        }
        anuncio(contenido, 3, AdSize.MEDIUM_RECTANGLE);
    }

    private void cargarFamilia() {
        enLaNube(() -> {
            miGrupo = Familia.miGrupo(this);
            integrantes = miGrupo == null ? new ArrayList<>() : Familia.integrantes(this);
            familiaCargada = true;
        }, "Listo");
    }

    private void invitar(String escrito) {
        String numero = Reglas.normalizar(escrito, Datos.codigoPais(this));
        if (!numero.matches("\\+[0-9]{8,15}")) { aviso("Escribe un número válido"); return; }
        if (integrantes.size() >= Familia.MAXIMO) { aviso("El grupo ya está completo"); return; }
        String grupo = miGrupo;
        String[] codigo = new String[1];
        enLaNube(() -> {
            codigo[0] = Familia.invitar(this, grupo, numero);
            runOnUiThread(() -> correo("", "Invitación al grupo " + grupo + " de CeroSpam",
                    "Te invito al grupo " + grupo + " de CeroSpam. Si aceptas, veré las llamadas que recibes y podré bloquear números en tu teléfono. "
                            + "Tu número: " + numero + ". Tu código: " + codigo[0] + " (dura 30 minutos)."));
        }, "Escribe el correo del integrante y envía el código");
    }

    private void unirme(String nombre, String numero, String codigo) {
        if (nombre.isEmpty() || nombre.length() > 40 || numero.trim().isEmpty() || codigo.trim().isEmpty()) {
            aviso("Completa tu nombre, número y código");
            return;
        }
        if (!tiene(Manifest.permission.READ_CALL_LOG)) {
            aviso("Primero activa el aviso de quién llama, en Llamadas");
            return;
        }
        if (Build.VERSION.SDK_INT >= 33 && !tiene(Manifest.permission.POST_NOTIFICATIONS)) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 8);
            return;
        }
        Familia.Invitacion[] i = new Familia.Invitacion[1];
        enLaNube(() -> {
            i[0] = Familia.revisar(this, codigo, numero);
            runOnUiThread(() -> new AlertDialog.Builder(this)
                    .setTitle("¿Unirte a " + i[0].nombreGrupo + "?")
                    .setMessage("El administrador podrá ver las llamadas que recibas desde ahora: número, nombre guardado, "
                            + "fecha y si contestaste, y podrá bloquear números en tu teléfono. No ve tus conversaciones, mensajes ni ubicación. "
                            + "Verás un aviso permanente y puedes salir cuando quieras.")
                    .setPositiveButton("Acepto", (d, w) -> enLaNube(() -> Familia.aceptar(this, i[0], nombre), "Ya estás en el grupo"))
                    .setNegativeButton("No", null).show());
        }, "Revisa lo que vas a compartir");
    }

    /** Llamadas de un integrante. Tocando una, el administrador bloquea ese número en su teléfono. */
    private void verLlamadas(Familia.Integrante m) {
        StringBuilder t = new StringBuilder();
        List<String> filas = new ArrayList<>(), numeros = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(m.llamadas.isEmpty() ? "[]" : m.llamadas);
            for (int i = 0; i < a.length(); i++) {
                JSONObject l = a.getJSONObject(i);
                String quien = l.optString("q"), numero = Reglas.normalizar(l.optString("n"), Datos.codigoPais(this));
                String linea = fecha(l.optLong("f")) + (l.optBoolean("c") ? "  Contestada\n" : "  No contestada\n")
                        + (quien.isEmpty() ? "" : quien + " · ") + l.optString("n");
                t.append(linea).append("\n\n");
                filas.add(linea + (m.bloqueados.contains(numero) ? "\n⊘ BLOQUEADO" : ""));
                numeros.add(numero);
            }
        } catch (JSONException x) { t.append("No se pudo leer"); }
        AlertDialog.Builder d = new AlertDialog.Builder(this).setTitle("Llamadas de " + m.nombre)
                .setPositiveButton("Cerrar", null)
                .setNeutralButton("Enviar a mi correo", (x, w) -> correo(Nube.correo(this),
                        "Reporte CeroSpam: llamadas de " + m.nombre, t.toString()));
        if (filas.isEmpty()) d.setMessage("Todavía no hay llamadas.");
        else d.setItems(filas.toArray(new String[0]), (x, i) -> bloquearIntegrante(m, numeros.get(i)));
        d.show();
    }

    private void bloquearIntegrante(Familia.Integrante m, String numero) {
        if (!numero.startsWith("+")) { aviso("Ese número no se puede bloquear"); return; }
        boolean estaba = m.bloqueados.contains(numero);
        confirmar((estaba ? "¿Desbloquear " : "¿Bloquear ") + numero + " en el teléfono de " + m.nombre + "?", () -> {
            Set<String> nuevos = new HashSet<>(m.bloqueados);
            if (estaba) nuevos.remove(numero); else nuevos.add(numero);
            enLaNube(() -> {
                Familia.bloquearEn(this, m, nuevos);
                m.bloqueados = nuevos;
            }, estaba ? "Desbloqueado" : "Bloqueado. Se aplica cuando su teléfono se actualice");
        });
    }

    // Abre la app de correo con el mensaje listo; la persona toca Enviar
    private void correo(String para, String asunto, String texto) {
        abrir(new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(para == null ? "" : para, "@")
                + "?subject=" + Uri.encode(asunto) + "&body=" + Uri.encode(texto))));
    }

    private void confirmar(String pregunta, Runnable si) {
        new AlertDialog.Builder(this).setTitle(pregunta)
                .setPositiveButton("Sí", (d, i) -> si.run())
                .setNegativeButton("No", null).show();
    }

    private LinearLayout caja(String titulo) {
        LinearLayout t = tarjeta();
        t.setPadding(e.dp(16), e.dp(14), e.dp(16), e.dp(14));
        t.addView(e.texto(titulo, 17, TEXTO, true));
        return t;
    }

    // ===== PIEZAS =====
    private LinearLayout tarjeta() {
        LinearLayout t = e.columna();
        t.setBackground(e.redondo(Color.WHITE, 18));
        t.setClipToOutline(true);
        t.setElevation(e.dp(1));
        return t;
    }

    private View fila(String nombre, boolean spam, String titulo, String detalle, int color,
                      int icono, Runnable boton, Runnable alTocar) {
        LinearLayout f = new LinearLayout(this);
        f.setGravity(Gravity.CENTER_VERTICAL);
        f.setPadding(e.dp(14), e.dp(12), e.dp(6), e.dp(12));
        f.addView(e.avatar(nombre, spam, 46));
        LinearLayout textos = e.columna();
        textos.setPadding(e.dp(14), 0, 0, 0);
        textos.addView(e.texto(titulo, 17, TEXTO, false));
        textos.addView(e.texto(detalle, 13, color, false));
        f.addView(textos, e.parte());
        ImageView i = e.icono(icono, GRIS);
        i.setPadding(e.dp(12), e.dp(12), e.dp(12), e.dp(12));
        i.setOnClickListener(v -> boton.run());
        f.addView(i, new LinearLayout.LayoutParams(e.dp(46), e.dp(46)));
        if (alTocar != null) f.setOnClickListener(v -> alTocar.run());
        return f;
    }

    private void activar(String texto, Runnable alTocar) {
        contenido.addView(boton(texto, alTocar), margen());
    }

    private Button boton(String t, Runnable alTocar) {
        Button b = new Button(this);
        b.setText(t);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setBackground(e.redondo(VERDE, 14));
        b.setOnClickListener(v -> alTocar.run());
        return b;
    }

    private EditText campo(LinearLayout donde, String pista, int tipo) {
        EditText c = new EditText(this);
        c.setHint(pista);
        c.setInputType(tipo);
        donde.addView(c);
        return c;
    }

    private void titulo(String t) {
        TextView v = e.texto(t, 16, TEXTO, true);
        v.setPadding(e.dp(4), e.dp(14), 0, e.dp(4));
        contenido.addView(v);
    }

    private TextView vacio(String t) {
        TextView v = e.texto(t, 15, GRIS, false);
        v.setGravity(Gravity.CENTER);
        v.setPadding(0, e.dp(40), 0, 0);
        return v;
    }

    private void interruptor(LinearLayout donde, String etiqueta, String clave, boolean inicial) {
        Switch s = new Switch(this);
        s.setText(etiqueta);
        s.setPadding(0, e.dp(12), 0, e.dp(12));
        s.setChecked(Datos.prefs(this).getBoolean(clave, inicial));
        s.setOnCheckedChangeListener((v, si) -> Datos.prefs(this).edit().putBoolean(clave, si).apply());
        donde.addView(s);
    }

    private LinearLayout.LayoutParams margen() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(0, e.dp(6), 0, e.dp(6));
        return p;
    }

    private String fecha(long t) {
        return new SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(new Date(t));
    }

    private boolean tiene(String permiso) {
        return checkSelfPermission(permiso) == PackageManager.PERMISSION_GRANTED;
    }

    private void llamar(String numero) {
        abrir(new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", numero, null)));
    }

    private void escribir(String numero) {
        abrir(new Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", numero, null)));
    }

    private void abrir(Intent i) {
        try { startActivity(i); }
        catch (RuntimeException x) { aviso("Este teléfono no tiene una app para eso"); }
    }

    private void aviso(String t) {
        Toast.makeText(this, t, Toast.LENGTH_LONG).show();
    }
}
