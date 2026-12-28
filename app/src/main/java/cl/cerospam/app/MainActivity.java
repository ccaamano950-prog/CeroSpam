package cl.cerospam.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.role.RoleManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.database.Cursor;
import android.provider.CallLog;
import android.provider.ContactsContract;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.widget.*;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity {
    private LinearLayout caja, menu;
    private int pestana;
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        caja = new LinearLayout(this);
        caja.setOrientation(LinearLayout.VERTICAL);
        int m = dp(20);
        caja.setPadding(m, m, m, m);
        ScrollView s = new ScrollView(this);
        s.addView(caja);
        menu = new LinearLayout(this);
        LinearLayout todo = new LinearLayout(this);
        todo.setOrientation(LinearLayout.VERTICAL);
        todo.setFitsSystemWindows(true);
        todo.addView(s, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        todo.addView(menu);
        setContentView(todo);
    }

    /** Guarda una copia achicada de la foto elegida. No necesita permisos. */
    @Override
    protected void onActivityResult(int codigo, int resultado, Intent datos) {
        super.onActivityResult(codigo, resultado, datos);
        if (codigo != 4 || resultado != RESULT_OK || datos == null || datos.getData() == null) return;
        try (FileOutputStream salida = new FileOutputStream(new File(getFilesDir(), "portada.jpg"))) {
            Bitmap b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), datos.getData()),
                    (dec, info, src) -> {
                        int ancho = info.getSize().getWidth(), alto = info.getSize().getHeight();
                        if (ancho > 1080) dec.setTargetSize(1080, Math.max(1, alto * 1080 / ancho));
                        dec.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    });
            b.compress(Bitmap.CompressFormat.JPEG, 85, salida);
        } catch (IOException e) {
            Toast.makeText(this, "No se pudo abrir esa imagen", Toast.LENGTH_LONG).show();
        }
        dibujar();
    }

    @Override
    protected void onResume() {
        super.onResume();
        dibujar();
    }

    private static final int VERDE = 0xFF0B8F5A, TEXTO = 0xFF152028, GRIS = 0xFF647480,
            SUAVE = 0xFFF1F4F6, ROJO = 0xFFD93636;

    private void dibujar() {
        caja.removeAllViews();
        menu.removeAllViews();
        encabezado();
        if (pestana == 0) llamadas();
        else if (pestana == 1) bloqueados();
        else ajustes();
        String[] nombres = {"Llamadas", "Bloqueados", "Ajustes"};
        for (int i = 0; i < nombres.length; i++) {
            final int n = i;
            TextView t = new TextView(this);
            t.setText(nombres[i]);
            t.setTextSize(15);
            t.setGravity(Gravity.CENTER);
            t.setTextColor(i == pestana ? VERDE : GRIS);
            t.setTypeface(null, i == pestana ? Typeface.BOLD : Typeface.NORMAL);
            t.setPadding(0, dp(16), 0, dp(16));
            t.setOnClickListener(v -> { pestana = n; dibujar(); });
            menu.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        }
    }

    private void encabezado() {
        LinearLayout fila = new LinearLayout(this);
        fila.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.logo);
        fila.addView(logo, new LinearLayout.LayoutParams(dp(44), dp(44)));
        TextView t = new TextView(this);
        t.setText("CeroSpam");
        t.setTextSize(24);
        t.setTypeface(null, Typeface.BOLD);
        t.setTextColor(TEXTO);
        t.setPadding(dp(12), 0, 0, 0);
        fila.addView(t);
        caja.addView(fila);
        texto("100% gratis. Los prefijos bloqueados ni siquiera suenan.", 13, VERDE);
    }

    // ===== LLAMADAS: activar la protección y ver las recientes =====
    private void llamadas() {
        RoleManager roles = getSystemService(RoleManager.class);
        if (!roles.isRoleHeld(RoleManager.ROLE_CALL_SCREENING))
            boton("Activar bloqueo de llamadas", () ->
                    startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING), 1));
        boolean permisos = tiene(Manifest.permission.READ_CONTACTS) && tiene(Manifest.permission.READ_PHONE_STATE)
                && tiene(Manifest.permission.READ_CALL_LOG);
        if (!permisos) boton("Activar aviso de quién llama", () -> requestPermissions(new String[]{
                Manifest.permission.READ_CONTACTS, Manifest.permission.READ_PHONE_STATE,
                Manifest.permission.READ_CALL_LOG}, 3));
        else if (!Settings.canDrawOverlays(this)) boton("Permitir el aviso en pantalla", () ->
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName()))));
        texto("Recientes", 20, TEXTO);
        if (!tiene(Manifest.permission.READ_CALL_LOG)) {
            texto("Activa el aviso para ver aquí tus llamadas.", 15, GRIS);
            return;
        }
        int total = 0;
        try (Cursor c = getContentResolver().query(CallLog.Calls.CONTENT_URI,
                new String[]{CallLog.Calls.NUMBER, CallLog.Calls.DATE}, null, null,
                CallLog.Calls.DATE + " DESC")) {
            while (c != null && total < 30 && c.moveToNext()) {
                String numero = c.getString(0);
                if (numero == null || numero.isEmpty()) continue;
                String nombre = Aviso.contacto(this, numero);
                String cuando = new SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(new Date(c.getLong(1)));
                boolean malo = nombre == null
                        && Reglas.coincide(numero, Datos.codigoPais(this), Datos.prefijos(this));
                fila(nombre != null ? nombre : numero, malo ? "Bloqueado · " + cuando : cuando,
                        malo ? ROJO : GRIS, () -> ficha(numero, nombre));
                total++;
            }
        }
        if (total == 0) texto("Todavía no hay llamadas.", 15, GRIS);
    }

    private void ficha(String numero, String nombre) {
        String[] opciones = nombre != null ? new String[]{"Llamar"}
                : new String[]{"Llamar", "Guardar contacto", "Bloquear número"};
        new AlertDialog.Builder(this).setTitle(nombre != null ? nombre : numero)
                .setItems(opciones, (d, i) -> {
                    if (i == 0) startActivity(new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", numero, null)));
                    else if (i == 1) startActivity(new Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI)
                            .putExtra(ContactsContract.Intents.Insert.PHONE, numero));
                    else {
                        Set<String> set = Datos.prefijos(this);
                        set.add(Reglas.normalizar(numero, Datos.codigoPais(this)));
                        Datos.guardarPrefijos(this, set);
                        Datos.anotar(this, "Bloqueaste " + numero);
                        dibujar();
                    }
                }).show();
    }

    // ===== BLOQUEADOS =====
    private void bloqueados() {
        EditText nuevo = campo("Ej: +56 600");
        boton("Agregar prefijo o número", () -> {
            String p = nuevo.getText().toString().replaceAll("[^0-9+]", "");
            if (!p.matches("\\+[0-9]{4,15}")) {
                Toast.makeText(this, "Escríbelo con + y el código del país", Toast.LENGTH_LONG).show();
                return;
            }
            Set<String> set = Datos.prefijos(this);
            set.add(p);
            Datos.guardarPrefijos(this, set);
            dibujar();
        });
        texto("Historial", 20, TEXTO);
        String h = Datos.prefs(this).getString("historial", "");
        texto(h.isEmpty() ? "Todavía nada." : h, 15, GRIS);
        texto("Prefijos y números bloqueados", 20, TEXTO);
        for (String p : Datos.prefijos(this)) fila(p, "Toca para quitar", GRIS, () -> {
            Set<String> set = Datos.prefijos(this);
            set.remove(p);
            Datos.guardarPrefijos(this, set);
            dibujar();
        });
    }

    // ===== AJUSTES: perfil y opciones =====
    private void ajustes() {
        File foto = new File(getFilesDir(), "portada.jpg");
        if (foto.exists()) {
            ImageView portada = new ImageView(this);
            portada.setImageBitmap(BitmapFactory.decodeFile(foto.getPath()));
            portada.setScaleType(ImageView.ScaleType.CENTER_CROP);
            caja.addView(portada, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(160)));
        }
        String miNumero = Datos.prefs(this).getString("numero", "");
        if (miNumero.isEmpty()) {
            EditText c = campo("Tu número, ej: +56 9 1234 5678");
            boton("Guardar mi número", () -> {
                String n = c.getText().toString().replaceAll("[^0-9+]", "");
                if (!n.matches("\\+?[0-9]{8,15}")) {
                    Toast.makeText(this, "Escribe un número válido", Toast.LENGTH_SHORT).show();
                    return;
                }
                Datos.prefs(this).edit().putString("numero", n).apply();
                dibujar();
            });
        } else texto("Mi número: " + miNumero, 16, TEXTO);
        boton(foto.exists() ? "Cambiar foto de portada" : "Poner foto de portada", () ->
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), 4));
        interruptor("Decir quién llama en voz alta", "voz", true);
        interruptor("Anti-bot (suena y corta)", "antibot", true);
        interruptor("Bloquear números extranjeros", "extranjeros", false);
        interruptor("Bloquear números ocultos", "ocultos", false);
    }

    private void fila(String titulo, String detalle, int color, Runnable alTocar) {
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.VERTICAL);
        f.setPadding(dp(16), dp(12), dp(16), dp(12));
        f.setBackground(redondo(SUAVE));
        TextView t = new TextView(this);
        t.setText(titulo);
        t.setTextSize(17);
        t.setTextColor(TEXTO);
        f.addView(t);
        TextView d = new TextView(this);
        d.setText(detalle);
        d.setTextSize(13);
        d.setTextColor(color);
        f.addView(d);
        f.setOnClickListener(v -> alTocar.run());
        caja.addView(f, margen());
    }

    private EditText campo(String pista) {
        EditText e = new EditText(this);
        e.setHint(pista);
        e.setInputType(InputType.TYPE_CLASS_PHONE);
        caja.addView(e);
        return e;
    }

    private GradientDrawable redondo(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(16));
        return g;
    }

    private LinearLayout.LayoutParams margen() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.setMargins(0, dp(4), 0, dp(4));
        return p;
    }

    private boolean tiene(String permiso) {
        return checkSelfPermission(permiso) == PackageManager.PERMISSION_GRANTED;
    }

    private void interruptor(String etiqueta, String clave, boolean inicial) {
        Switch s = new Switch(this);
        s.setText(etiqueta);
        s.setPadding(0, dp(10), 0, dp(10));
        s.setChecked(Datos.prefs(this).getBoolean(clave, inicial));
        s.setOnCheckedChangeListener((v, si) -> Datos.prefs(this).edit().putBoolean(clave, si).apply());
        caja.addView(s);
    }

    private TextView texto(String t, int tam, int color) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(tam);
        v.setTextColor(color);
        v.setPadding(0, dp(10), 0, dp(6));
        caja.addView(v);
        return v;
    }

    private void boton(String t, Runnable alTocar) {
        Button b = new Button(this);
        b.setText(t);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setBackground(redondo(VERDE));
        b.setOnClickListener(v -> alTocar.run());
        caja.addView(b, margen());
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
