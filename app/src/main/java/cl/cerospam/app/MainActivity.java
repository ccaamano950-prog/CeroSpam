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
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.CallLog;
import android.provider.ContactsContract;
import android.provider.Settings;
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
    private List<Familia.Integrante> integrantes = new ArrayList<>();
    private boolean familiaCargada;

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
        if (codigo != 4 || resultado != RESULT_OK || datos == null || datos.getData() == null) return;
        try (FileOutputStream salida = new FileOutputStream(new File(getFilesDir(), "portada.jpg"))) {
            Bitmap b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), datos.getData()),
                    (dec, info, src) -> {
                        int ancho = info.getSize().getWidth(), alto = info.getSize().getHeight();
                        if (ancho > 1080) dec.setTargetSize(1080, Math.max(1, alto * 1080 / ancho));
                        dec.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    });
            b.compress(Bitmap.CompressFormat.JPEG, 85, salida);
        } catch (IOException x) {
            aviso("No se pudo abrir esa imagen");
        }
        dibujar();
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
        t.addView(e.texto("Tu nombre y número se guardan en CeroSpam y los verá quien reciba tu llamada "
                + "y no te tenga en sus contactos. No necesitas correo.", 14, GRIS, false));
        EditText nombre = campo(t, "Tu nombre", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        nombre.setText(Datos.prefs(this).getString("nombre", ""));
        EditText numero = campo(t, "Tu número, ej: +56 9 1234 5678", InputType.TYPE_CLASS_PHONE);
        numero.setText(Datos.prefs(this).getString("numero", ""));
        t.addView(boton("Registrar", () -> {
            String n = nombre.getText().toString().trim();
            String num = Reglas.normalizar(numero.getText().toString(), Datos.codigoPais(this));
            if (n.length() < 2 || n.length() > 40 || !num.matches("\\+[0-9]{8,15}")) {
                aviso("Escribe tu nombre y un número válido");
                return;
            }
            enLaNube(() -> Perfil.registrar(this, num, n), "Listo, quedaste registrado");
        }), margen());
    }

    // ===== PANTALLA PRINCIPAL =====
    private void dibujar() {
        pantalla.removeAllViews();
        if (!Perfil.registrado(this) && !Datos.prefs(this).getBoolean("sin_registro", false)) { registro(); return; }
        if (detalle != null) { ficha(); return; }
        encabezado();
        FrameLayout centro = new FrameLayout(this);
        ScrollView s = new ScrollView(this);
        contenido = e.columna();
        contenido.setPadding(e.dp(16), e.dp(4), e.dp(16), e.dp(90));
        s.addView(contenido);
        centro.addView(s);
        if (pestana == 0) {
            llamadas();
            FrameLayout marcar = new FrameLayout(this);
            marcar.setBackground(e.degradado(VERDE, NOCHE, 20));
            marcar.setElevation(e.dp(6));
            marcar.addView(e.icono(R.drawable.ic_teclado, Color.WHITE),
                    new FrameLayout.LayoutParams(e.dp(26), e.dp(26), Gravity.CENTER));
            marcar.setOnClickListener(v -> abrir(new Intent(Intent.ACTION_DIAL)));
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(e.dp(62), e.dp(62), Gravity.BOTTOM | Gravity.END);
            p.setMargins(0, 0, e.dp(18), e.dp(18));
            centro.addView(marcar, p);
        } else if (pestana == 1) mensajes();
        else if (pestana == 2) bloqueados();
        else if (pestana == 3) ajustes();
        else familia();
        pantalla.addView(centro, new LinearLayout.LayoutParams(-1, 0, 1));
        if (pestana <= 2 && !Regalo.premium(this)) anuncio();
        menu();
    }

    // ===== ANUNCIOS (de prueba: al tener cuenta de AdMob se cambian los dos ID) =====
    private static final String ANUNCIO_ID = "ca-app-pub-3940256099942544/6300978111";
    private AdView publicidad;

    /** Franja pequeña sobre el menú. Nunca en el aviso de llamada entrante. */
    private void anuncio() {
        if (publicidad == null) {
            MobileAds.initialize(this);
            publicidad = new AdView(this);
            publicidad.setAdUnitId(ANUNCIO_ID);
            publicidad.setAdSize(AdSize.BANNER);
            publicidad.loadAd(new AdRequest.Builder().build());
        } else if (publicidad.getParent() != null) {
            ((ViewGroup) publicidad.getParent()).removeView(publicidad);
        }
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.gravity = Gravity.CENTER_HORIZONTAL;
        p.setMargins(0, e.dp(4), 0, e.dp(4));
        pantalla.addView(publicidad, p);
    }

    private void encabezado() {
        LinearLayout fila = new LinearLayout(this);
        fila.setGravity(Gravity.CENTER_VERTICAL);
        fila.setPadding(e.dp(14), e.dp(6), e.dp(14), e.dp(6));
        fila.setBackground(e.redondo(Color.WHITE, 30));
        fila.setElevation(e.dp(3));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.logo);
        fila.addView(logo, new LinearLayout.LayoutParams(e.dp(38), e.dp(38)));
        if (pestana == 0) {
            EditText buscar = new EditText(this);
            buscar.setHint("Buscar contacto o número");
            buscar.setText(busqueda);
            buscar.setTextSize(16);
            buscar.setSingleLine();
            buscar.setBackground(null);
            buscar.setPadding(e.dp(12), e.dp(8), 0, e.dp(8));
            buscar.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                public void onTextChanged(CharSequence s, int a, int b, int c) {}
                public void afterTextChanged(Editable s) { busqueda = s.toString(); recientes(); }
            });
            fila.addView(buscar, e.parte());
        } else {
            String[] titulos = {"", "Mensajes", "Bloqueados", "Ajustes", "Familia"};
            TextView t = e.texto(titulos[pestana], 20, TEXTO, true);
            t.setPadding(e.dp(12), e.dp(8), 0, e.dp(8));
            fila.addView(t, e.parte());
        }
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(e.dp(14), e.dp(10), e.dp(14), e.dp(8));
        pantalla.addView(fila, p);
    }

    private void menu() {
        LinearLayout menu = new LinearLayout(this);
        menu.setBackgroundColor(Color.WHITE);
        menu.setElevation(e.dp(8));
        String[] nombres = {"Llamadas", "Mensajes", "Bloqueados", "Ajustes", "Familia"};
        int[] iconos = {R.drawable.ic_telefono, R.drawable.ic_mensaje, R.drawable.ic_bloqueo, R.drawable.ic_ajustes, R.drawable.ic_familia};
        for (int i = 0; i < nombres.length; i++) {
            final int n = i;
            boolean si = i == pestana;
            LinearLayout col = e.columna();
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            col.setPadding(0, e.dp(8), 0, e.dp(8));
            FrameLayout pastilla = new FrameLayout(this);
            if (si) pastilla.setBackground(e.redondo(0x220B8F5A, 16));
            pastilla.addView(e.icono(iconos[i], si ? VERDE : GRIS),
                    new FrameLayout.LayoutParams(e.dp(22), e.dp(22), Gravity.CENTER));
            col.addView(pastilla, new LinearLayout.LayoutParams(e.dp(56), e.dp(30)));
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
                () -> { pestana = 4; dibujar(); });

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
        for (Registro r : leer()) {
            boolean perdida = r.tipo == CallLog.Calls.MISSED_TYPE;
            if (filtro == 1 && !perdida || filtro == 2 && !r.bloqueado) continue;
            if (!q.isEmpty() && !r.numero.contains(q)
                    && (r.nombre == null || !r.nombre.toLowerCase(Locale.ROOT).contains(q))) continue;
            String titulo = (r.nombre != null ? r.nombre : r.numero) + (r.veces > 1 ? "  (" + r.veces + ")" : "");
            String tipo = r.bloqueado ? "⊘ Bloqueado" : perdida ? "↙ Perdida"
                    : r.tipo == CallLog.Calls.OUTGOING_TYPE ? "↗ Saliente"
                    : r.tipo == CallLog.Calls.INCOMING_TYPE ? "↙ Entrante" : "⊘ Rechazada";
            tarjeta.addView(fila(r.nombre, r.bloqueado, titulo, tipo + "  •  " + fecha(r.fecha),
                    r.bloqueado || perdida ? ROJO : GRIS, R.drawable.ic_telefono,
                    () -> llamar(r.numero), () -> verFicha(r.numero, r.nombre)));
        }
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
        arriba.setBackground(e.degradado(bloqueado ? ROJO : VERDE, bloqueado ? 0xFF5C1010 : NOCHE, 0));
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
        LinearLayout nuevo = tarjeta();
        nuevo.setPadding(e.dp(16), e.dp(14), e.dp(16), e.dp(14));
        nuevo.addView(e.texto("Escribir un mensaje", 17, TEXTO, true));
        EditText para = campo(nuevo, "Número, ej: +56 9 1234 5678", InputType.TYPE_CLASS_PHONE);
        nuevo.addView(boton("Escribir SMS", () -> escribir(para.getText().toString())), margen());
        contenido.addView(nuevo, margen());

        LinearLayout revisar = tarjeta();
        revisar.setPadding(e.dp(16), e.dp(14), e.dp(16), e.dp(14));
        revisar.addView(e.texto("¿Te llegó un mensaje raro?", 17, TEXTO, true));
        revisar.addView(e.texto("Pégalo aquí, o compártelo desde otra app hacia CeroSpam.", 13, GRIS, false));
        EditText texto = campo(revisar, "Texto del mensaje", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        texto.setText(borrador);
        EditText de = campo(revisar, "Número que lo envió (opcional)", InputType.TYPE_CLASS_PHONE);
        TextView resultado = e.texto("", 15, TEXTO, true);
        revisar.addView(boton("Revisar", () -> {
            borrador = texto.getText().toString();
            boolean malo = Reglas.textoSospechoso(borrador);
            resultado.setTextColor(malo ? ROJO : GRIS);
            resultado.setText(malo ? "⚠ Parece una estafa. No abras el enlace."
                    : "No encontré señales claras. Igual no des claves ni dinero.");
        }), margen());
        revisar.addView(resultado);
        revisar.addView(boton("Reportar al que lo envió", () -> {
            String n = de.getText().toString().replaceAll("[^0-9+]", "");
            if (n.length() < 4) aviso("Escribe el número que lo envió");
            else reportar(n);
        }), margen());
        contenido.addView(revisar, margen());
    }

    // ===== BLOQUEADOS: tus reportes, prefijos e historial =====
    private void bloqueados() {
        LinearLayout agregar = tarjeta();
        agregar.setPadding(e.dp(16), e.dp(10), e.dp(16), e.dp(10));
        EditText nuevo = campo(agregar, "Ej: +56 600", InputType.TYPE_CLASS_PHONE);
        agregar.addView(boton("Bloquear prefijo o número", () -> {
            String p = nuevo.getText().toString().replaceAll("[^0-9+]", "");
            if (!p.matches("\\+[0-9]{4,15}")) { aviso("Escríbelo con + y el código del país"); return; }
            if (p.length() >= 10) preguntarBloqueo(p);   // número completo
            else { Datos.bloquearSoloAqui(this, p); dibujar(); }   // prefijo: solo para mí
        }), margen());
        contenido.addView(agregar, margen());

        Set<String> mios = Datos.reportados(this);
        if (!mios.isEmpty()) {
            titulo("Reportados por ti");
            LinearLayout t = tarjeta();
            for (String n : mios) t.addView(fila(null, true, n, "Permanente  •  " + Datos.motivo(this, n), ROJO,
                    R.drawable.ic_listo, () -> desbloquear(n), () -> verFicha(n, Aviso.contacto(this, n))));
            contenido.addView(t, margen());
        }
        // La lista de fábrica y la lista común no se muestran: solo lo que bloqueaste tú
        Set<String> propios = Datos.prefijos(this);
        propios.removeAll(Arrays.asList(Reglas.DE_FABRICA));
        propios.removeAll(mios);
        if (!propios.isEmpty()) {
            titulo("Bloqueados por ti");
            LinearLayout t = tarjeta();
            for (String p : propios) t.addView(fila(null, true, p, "Toca ✓ para desbloquear", GRIS,
                    R.drawable.ic_listo, () -> desbloquear(p), null));
            contenido.addView(t, margen());
        }
        contenido.addView(e.texto("✓ La protección automática está activa. Con tu cuenta, los números que 3 personas "
                + "bloquean o reportan quedan bloqueados para todos.", 14, GRIS, false), margen());

        String h = Datos.prefs(this).getString("historial", "");
        if (!h.isEmpty()) {
            titulo("Historial");
            LinearLayout c = tarjeta();
            c.setPadding(e.dp(16), e.dp(12), e.dp(16), e.dp(12));
            c.addView(e.texto(h, 14, GRIS, false));
            contenido.addView(c, margen());
        }
    }

    private void desbloquear(String n) {
        new AlertDialog.Builder(this).setTitle("¿Desbloquear " + n + "?")
                .setPositiveButton("Desbloquear", (d, i) -> { Datos.desbloquear(this, n); dibujar(); })
                .setNegativeButton("Cancelar", null).show();
    }

    // ===== AJUSTES: foto de portada, tu número y opciones =====
    private void ajustes() {
        LinearLayout yo = tarjeta();
        yo.setPadding(e.dp(16), e.dp(14), e.dp(16), e.dp(14));
        formularioRegistro(yo);
        contenido.addView(yo, margen());
        cuenta();
        LinearLayout perfil = tarjeta();
        File foto = new File(getFilesDir(), "portada.jpg");
        ImageView portada = new ImageView(this);
        portada.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if (foto.exists()) portada.setImageBitmap(BitmapFactory.decodeFile(foto.getPath()));
        else portada.setBackground(e.degradado(VERDE, NOCHE, 0));
        perfil.addView(portada, new LinearLayout.LayoutParams(-1, e.dp(170)));
        LinearLayout abajo = e.columna();
        abajo.setPadding(e.dp(16), e.dp(12), e.dp(16), e.dp(12));
        abajo.addView(e.texto("Esta foto aparece en el aviso cuando te llaman.", 13, GRIS, false));
        String mio = Datos.prefs(this).getString("numero", "");
        if (mio.isEmpty()) {
            EditText c = campo(abajo, "Tu número, ej: +56 9 1234 5678", InputType.TYPE_CLASS_PHONE);
            abajo.addView(boton("Guardar mi número", () -> {
                String n = c.getText().toString().replaceAll("[^0-9+]", "");
                if (!n.matches("\\+?[0-9]{8,15}")) { aviso("Escribe un número válido"); return; }
                Datos.prefs(this).edit().putString("numero", n).apply();
                dibujar();
            }), margen());
        } else abajo.addView(e.texto("Mi número: " + mio, 18, TEXTO, true));
        abajo.addView(boton(foto.exists() ? "Cambiar foto de portada" : "Poner foto de portada", () ->
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), 4)), margen());
        perfil.addView(abajo);
        contenido.addView(perfil, margen());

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

    // ===== PLANES Y PRECIOS (todavía no se cobra) =====
    private void planes() {
        titulo("Planes y precios");
        plan("Bloqueo y aviso de llamadas", "Gratis", "Bloquear, reportar y saber quién llama.");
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
                    enLaNube(() -> Regalo.activar(this, c), "¡Código activado! Sin anuncios por 3 meses");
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
                if (m.equals("Sesión iniciada")) revisarMiNumero();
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
        if (Nube.correo(this) == null) {
            contenido.addView(vacio("Para usar el grupo familiar, primero crea tu cuenta en Ajustes."));
            return;
        }
        String comparto = Familia.compartoCon(this);
        LinearLayout mio = caja("Mi grupo familiar");
        if (!familiaCargada) {
            mio.addView(e.texto("Toca para cargar o crear tu grupo.", 13, GRIS, false));
            mio.addView(boton("Ver mi grupo", this::cargarFamilia), margen());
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
            mio.addView(e.texto("Toca un nombre para ver sus llamadas recibidas.", 13, GRIS, false));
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

        LinearLayout unir = caja(comparto == null ? "Unirme a un grupo" : "Estás en " + comparto);
        if (comparto != null) {
            unir.addView(e.texto("El administrador ve las llamadas que recibes: número, nombre guardado, fecha y si contestaste.", 14, GRIS, false));
            unir.addView(boton("Salir del grupo", () -> confirmar("¿Salir de " + comparto + "?",
                    () -> enLaNube(() -> Familia.salir(this), "Saliste del grupo"))), margen());
        } else {
            EditText nombre = campo(unir, "Tu nombre", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
            EditText numero = campo(unir, "Tu número", InputType.TYPE_CLASS_PHONE);
            numero.setText(Datos.prefs(this).getString("numero", ""));
            EditText codigo = campo(unir, "Código que te enviaron", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
            unir.addView(boton("Revisar invitación", () -> unirme(nombre.getText().toString().trim(),
                    numero.getText().toString(), codigo.getText().toString())), margen());
        }
        contenido.addView(unir, margen());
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
                    "Te invito al grupo " + grupo + " de CeroSpam. Si aceptas, veré las llamadas que recibes. "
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
                            + "fecha y si contestaste. No ve tus conversaciones, mensajes ni ubicación. "
                            + "Verás un aviso permanente y puedes salir cuando quieras.")
                    .setPositiveButton("Acepto", (d, w) -> enLaNube(() -> Familia.aceptar(this, i[0], nombre), "Ya estás en el grupo"))
                    .setNegativeButton("No", null).show());
        }, "Revisa lo que vas a compartir");
    }

    private void verLlamadas(Familia.Integrante m) {
        StringBuilder t = new StringBuilder();
        try {
            JSONArray a = new JSONArray(m.llamadas.isEmpty() ? "[]" : m.llamadas);
            for (int i = 0; i < a.length(); i++) {
                JSONObject l = a.getJSONObject(i);
                String quien = l.optString("q");
                t.append(fecha(l.optLong("f"))).append(l.optBoolean("c") ? "  Contestada\n" : "  No contestada\n")
                        .append(quien.isEmpty() ? "" : quien + " · ").append(l.optString("n")).append("\n\n");
            }
        } catch (JSONException x) { t.append("No se pudo leer"); }
        new AlertDialog.Builder(this).setTitle("Llamadas de " + m.nombre)
                .setMessage(t.length() == 0 ? "Todavía no hay llamadas." : t.toString())
                .setPositiveButton("Cerrar", null)
                .setNeutralButton("Enviar a mi correo", (d, w) -> correo(Nube.correo(this),
                        "Reporte CeroSpam: llamadas de " + m.nombre, t.toString())).show();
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
        t.setBackground(e.redondo(Color.WHITE, 20));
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
        b.setBackground(e.degradado(VERDE, 0xFF0D6E6A, 24));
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
