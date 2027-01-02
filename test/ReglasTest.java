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
        ok(!cl.cerospam.app.Reglas.bloqueado("+56948825123", "+56", false, false, no, no, p), "desconocido normal");
        var R = "+56";
        ok(cl.cerospam.app.Reglas.numeroFalso("+56900000000"), "ceros");
        ok(cl.cerospam.app.Reglas.numeroFalso("1111111111"), "unos");
        ok(cl.cerospam.app.Reglas.numeroFalso("+56912345678"), "escalera");
        ok(!cl.cerospam.app.Reglas.numeroFalso("+56948825000"), "número real");
        ok(cl.cerospam.app.Reglas.bloqueado("+56900000000", "+56", false, false, no, no, p), "falso bloqueado");
        ok(cl.cerospam.app.Reglas.normalizar("+244+56948825000", R).equals("+56948825000"), "sin doble prefijo");
        ok(cl.cerospam.app.Reglas.normalizar("56948825000", R).equals("+56948825000"), "sin el +");
        ok(cl.cerospam.app.Reglas.fijarPrefijo("+56", "+5", R).equals("+5"), "cambiar de país");
        ok(cl.cerospam.app.Reglas.fijarPrefijo("+56", "56", R).equals("+56"), "el + no se borra");
        ok(cl.cerospam.app.Reglas.fijarPrefijo("+56", "", R).equals("+56"), "campo vacío");
        ok(cl.cerospam.app.Reglas.fijarPrefijo("+56", "912345678", R).equals("+56912345678"), "reescrito");
        ok(cl.cerospam.app.Reglas.fijarPrefijo("+56", "+56+244", R).equals("+244"), "pegado encima");
        ok(cl.cerospam.app.Reglas.remitenteSpam("200032", R), "número corto");
        ok(cl.cerospam.app.Reglas.remitenteSpam("+5623332267", R), "fijo");
        ok(cl.cerospam.app.Reglas.remitenteSpam("+5491112345678", R), "extranjero sms");
        ok(!cl.cerospam.app.Reglas.remitenteSpam("+56 9 4882 5000", R), "celular");
        ok(!cl.cerospam.app.Reglas.remitenteSpam("912345678", R), "celular sin código");
        ok(!cl.cerospam.app.Reglas.remitenteSpam("MiBanco", R), "nombre");
        ok(cl.cerospam.app.Paises.deNumero("+56912345678", "US").equals("CL"), "bandera Chile");
        ok(cl.cerospam.app.Paises.deNumero("+244900000000", "CL").equals("AO"), "bandera Angola");
        ok(cl.cerospam.app.Paises.deNumero("+12025550100", "CL").equals("US"), "+1");
        ok(cl.cerospam.app.Paises.deNumero("+12025550100", "CA").equals("CA"), "+1 respeta");
        ok(cl.cerospam.app.Paises.deNumero("+", "CL") == null, "solo +");
        ok(cl.cerospam.app.Reglas.textoSospechoso("Se acreditaron $420.386. Retira https://bit.ly/x"), "estafa saldo");
        System.out.println("PRUEBAS OK");
    }
}
