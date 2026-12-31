package cl.cerospam.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

// ===== COLORES Y PIEZAS DEL DISEÑO (las usan la app y el aviso de llamada) =====
final class Estilo {
    static final int VERDE = 0xFF0B8F5A, NOCHE = 0xFF0A2447, TEXTO = 0xFF152028, GRIS = 0xFF647480,
            SUAVE = 0xFFF1F4F6, AZUL = 0xFF14385C, CELESTE = 0xFF2185B8, FONDO = 0xFFF3F7F5, ROJO = 0xFFE5484D;
    private static final int[] TONOS = {0xFF0B8F5A, 0xFF1D5FA8, 0xFF6B4BB8, 0xFF0E7C86, 0xFFB0562B, 0xFFA8386B};

    private final Context c;

    Estilo(Context c) { this.c = c; }

    int dp(int v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    LinearLayout columna() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    TextView texto(String t, int tam, int color, boolean negrita) {
        TextView v = new TextView(c);
        v.setText(Idioma.t(t));
        v.setTextSize(tam);
        v.setTextColor(color);
        if (negrita) v.setTypeface(null, Typeface.BOLD);
        return v;
    }

    GradientDrawable redondo(int color, int radio) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radio));
        return g;
    }

    GradientDrawable degradado(int arriba, int abajo, int radio) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{arriba, abajo});
        g.setCornerRadius(dp(radio));
        return g;
    }

    ImageView icono(int dibujo, int color) {
        ImageView i = new ImageView(c);
        i.setImageResource(dibujo);
        i.setImageTintList(ColorStateList.valueOf(color));
        return i;
    }

    /** Círculo con la inicial del nombre, o un ícono si es desconocido o spam. */
    View avatar(String nombre, boolean spam, int tam) {
        FrameLayout f = new FrameLayout(c);
        int color = spam ? ROJO : nombre == null ? 0xFF8695A0 : TONOS[Math.floorMod(nombre.hashCode(), TONOS.length)];
        GradientDrawable g = redondo(color, tam / 2);
        g.setStroke(dp(2), 0x66FFFFFF);
        f.setBackground(g);
        if (nombre != null && !nombre.isEmpty() && !spam) {
            TextView t = texto(nombre.substring(0, nombre.offsetByCodePoints(0, 1)).toUpperCase(), tam * 2 / 5, Color.WHITE, true);
            t.setGravity(Gravity.CENTER);
            f.addView(t, new FrameLayout.LayoutParams(-1, -1));
        } else {
            f.addView(icono(spam ? R.drawable.ic_bloqueo : R.drawable.ic_telefono, Color.WHITE),
                    new FrameLayout.LayoutParams(dp(tam / 2), dp(tam / 2), Gravity.CENTER));
        }
        f.setLayoutParams(new LinearLayout.LayoutParams(dp(tam), dp(tam)));
        return f;
    }

    /** Botón redondo con ícono y nombre debajo. */
    View accion(int dibujo, String nombre, int color, Runnable alTocar) {
        LinearLayout l = columna();
        l.setGravity(Gravity.CENTER_HORIZONTAL);
        FrameLayout circulo = new FrameLayout(c);
        circulo.setBackground(redondo((color & 0x00FFFFFF) | 0x1F000000, 26));
        circulo.addView(icono(dibujo, color), new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
        l.addView(circulo, new LinearLayout.LayoutParams(dp(52), dp(52)));
        TextView t = texto(nombre, 12, TEXTO, false);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(6), 0, 0);
        l.addView(t);
        l.setOnClickListener(v -> alTocar.run());
        return l;
    }

    LinearLayout.LayoutParams caja(int ancho, int alto, int arriba) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(ancho), dp(alto));
        p.setMargins(0, dp(arriba), 0, dp(8));
        return p;
    }

    LinearLayout.LayoutParams parte() { return new LinearLayout.LayoutParams(0, -2, 1); }
}
