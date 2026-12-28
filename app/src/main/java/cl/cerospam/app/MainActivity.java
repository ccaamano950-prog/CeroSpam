package cl.cerospam.app;

import android.Manifest;
import android.app.Activity;
import android.app.role.RoleManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.widget.*;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Set;

public class MainActivity extends Activity {
    private LinearLayout caja;
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        caja = new LinearLayout(this);
        caja.setOrientation(LinearLayout.VERTICAL);
        int m = dp(20);
        caja.setPadding(m, m, m, m);
        ScrollView s = new ScrollView(this);
        s.setFitsSystemWindows(true);
        s.addView(caja);
        setContentView(s);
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

    private void dibujar() {
        caja.removeAllViews();
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.logo);
        caja.addView(logo, new LinearLayout.LayoutParams(dp(110), dp(110)) {{ gravity = Gravity.CENTER_HORIZONTAL; }});
        TextView nombre = texto("CeroSpam", 28, Color.WHITE);
        nombre.setGravity(Gravity.CENTER);

        // ===== PERFIL: número y foto de portada (quedan solo en este teléfono) =====
        File foto = new File(getFilesDir(), "portada.jpg");
        if (foto.exists()) {
            ImageView portada = new ImageView(this);
            portada.setImageBitmap(BitmapFactory.decodeFile(foto.getPath()));
            portada.setScaleType(ImageView.ScaleType.CENTER_CROP);
            caja.addView(portada, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(160)));
        }
        String miNumero = Datos.prefs(this).getString("numero", "");
        if (miNumero.isEmpty()) {
            EditText campo = new EditText(this);
            campo.setHint("Tu número, ej: +56 9 1234 5678");
            campo.setInputType(InputType.TYPE_CLASS_PHONE);
            caja.addView(campo);
            boton("Guardar mi número", () -> {
                String n = campo.getText().toString().replaceAll("[^0-9+]", "");
                if (!n.matches("\\+?[0-9]{8,15}")) {
                    Toast.makeText(this, "Escribe un número válido", Toast.LENGTH_SHORT).show();
                    return;
                }
                Datos.prefs(this).edit().putString("numero", n).apply();
                dibujar();
            });
        } else texto("Mi número: " + miNumero, 16, Color.LTGRAY);
        boton(foto.exists() ? "Cambiar foto de portada" : "Poner foto de portada", () ->
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), 4));

        RoleManager roles = getSystemService(RoleManager.class);
        boolean llamadas = roles.isRoleHeld(RoleManager.ROLE_CALL_SCREENING);
        boolean permisos = tiene(Manifest.permission.READ_CONTACTS) && tiene(Manifest.permission.READ_PHONE_STATE)
                && tiene(Manifest.permission.READ_CALL_LOG);
        boolean encima = Settings.canDrawOverlays(this);
        boton(permisos && encima ? "✔ Aviso de quién llama activo" : "Activar aviso de quién llama", () -> {
            if (!permisos) requestPermissions(new String[]{Manifest.permission.READ_CONTACTS,
                    Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG}, 3);
            else if (!encima) startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
        });
        interruptor("Decir quién llama en voz alta", "voz", true);
        interruptor("Anti-bot (suena y corta)", "antibot", true);
        interruptor("Bloquear números extranjeros", "extranjeros", false);
        interruptor("Bloquear números ocultos", "ocultos", false);

        texto("Prefijos bloqueados", 20, Color.WHITE);
        EditText nuevo = new EditText(this);
        nuevo.setHint("Ej: +56 600");
        nuevo.setInputType(InputType.TYPE_CLASS_PHONE);
        caja.addView(nuevo);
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
        texto("Toca uno para quitarlo", 13, Color.GRAY);
        for (String p : Datos.prefijos(this)) boton(p + "   ✕", () -> {
            Set<String> set = Datos.prefijos(this);
            set.remove(p);
            Datos.guardarPrefijos(this, set);
            dibujar();
        });

        texto("Bloqueados", 20, Color.WHITE);
        String h = Datos.prefs(this).getString("historial", "");
        texto(h.isEmpty() ? "Todavía nada." : h, 15, Color.LTGRAY);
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
        b.setOnClickListener(v -> alTocar.run());
        caja.addView(b);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
