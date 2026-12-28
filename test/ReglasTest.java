import java.util.*;
public class ReglasTest {
    static void ok(boolean b, String que) { if (!b) throw new AssertionError(que); }
    public static void main(String[] a) {
        var p = Arrays.asList(cl.cerospam.app.Reglas.DE_FABRICA);
        ok(cl.cerospam.app.Reglas.coincide("6001234567", "+56", p), "600 local");
        ok(cl.cerospam.app.Reglas.coincide("+56 809 123 456", "+56", p), "809");
        ok(!cl.cerospam.app.Reglas.coincide("+56912345678", "+56", p), "celular normal");
        ok(cl.cerospam.app.Reglas.coincide("0303 1234567", "+55", p), "Brasil");
        ok(cl.cerospam.app.Reglas.esExtranjero("+5491112345678", "+56"), "extranjero");
        ok(!cl.cerospam.app.Reglas.pareceNumero("Mamá"), "contacto");
        ok(cl.cerospam.app.Reglas.textoSospechoso("Ganaste un premio, entra a www.x.com"), "spam");
        ok(!cl.cerospam.app.Reglas.textoSospechoso("Tu código es 1234. Oferta en www.x.com"), "nunca ocultar códigos");
        var no = new HashSet<String>();
        var uno = Set.of("+56912345678");
        ok(cl.cerospam.app.Reglas.bloqueado("912345678", "+56", true, false, no, uno, p), "mi reporte bloquea siempre");
        ok(!cl.cerospam.app.Reglas.bloqueado("+56600123456", "+56", false, false, Set.of("+56600123456"), no, p), "desbloqueado manda");
        ok(!cl.cerospam.app.Reglas.bloqueado("+56912345678", "+56", false, false, no, no, p), "desconocido normal");
        System.out.println("PRUEBAS OK");
    }
}
