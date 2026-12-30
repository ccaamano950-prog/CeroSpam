package cl.cerospam.app;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.util.Base64;
import android.view.View;
import android.widget.ImageView;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;

// ===== MI FOTO (opcional): cuadrada y pequeña, para que la vea quien reciba mi llamada =====
final class Foto {
    private Foto() {}
    private static final int LADO = 256;

    static File archivo(Context c) { return new File(c.getFilesDir(), "mifoto.jpg"); }

    static void guardar(Context c, ContentResolver r, Uri origen) throws IOException {
        Bitmap b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(r, origen), (dec, info, src) -> {
            int ancho = info.getSize().getWidth(), alto = info.getSize().getHeight();
            double escala = Math.min(1.0, (double) LADO / Math.max(1, Math.min(ancho, alto)));
            dec.setTargetSize(Math.max(1, (int) Math.round(ancho * escala)), Math.max(1, (int) Math.round(alto * escala)));
            dec.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
        });
        int lado = Math.min(b.getWidth(), b.getHeight());
        Bitmap cuadrada = Bitmap.createBitmap(b, (b.getWidth() - lado) / 2, (b.getHeight() - lado) / 2, lado, lado);
        try (FileOutputStream salida = new FileOutputStream(archivo(c))) {
            cuadrada.compress(Bitmap.CompressFormat.JPEG, 75, salida);
        }
    }

    static Bitmap mia(Context c) {
        return archivo(c).exists() ? BitmapFactory.decodeFile(archivo(c).getPath()) : null;
    }

    /** La foto como texto para guardarla en el perfil, o "" si no hay. */
    static String texto(Context c) throws IOException {
        if (!archivo(c).exists()) return "";
        try (FileInputStream in = new FileInputStream(archivo(c))) {
            ByteArrayOutputStream todo = new ByteArrayOutputStream();
            byte[] parte = new byte[8192];
            for (int n; (n = in.read(parte)) > 0; ) todo.write(parte, 0, n);
            return Base64.encodeToString(todo.toByteArray(), Base64.NO_WRAP);
        }
    }

    static Bitmap leer(String texto) {
        if (texto == null || texto.isEmpty() || texto.length() > 80000) return null;
        try {
            byte[] d = Base64.decode(texto, Base64.DEFAULT);
            return BitmapFactory.decodeByteArray(d, 0, d.length);
        } catch (IllegalArgumentException x) { return null; }
    }

    static View circulo(Context c, Estilo e, Bitmap foto, int tam) {
        ImageView i = new ImageView(c);
        i.setImageBitmap(foto);
        i.setScaleType(ImageView.ScaleType.CENTER_CROP);
        i.setBackground(e.redondo(0xFFDDE4EA, tam / 2));
        i.setClipToOutline(true);
        return i;
    }
}
