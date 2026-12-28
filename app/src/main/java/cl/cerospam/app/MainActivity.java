package cl.cerospam.app;

import android.Manifest;
import android.app.Activity;
import android.app.role.RoleManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.widget.*;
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
