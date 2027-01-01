package cl.cerospam.app;

// ===== NÚMEROS DE EMERGENCIA DE CHILE: {ícono, nombre, para qué, número}. El orden lo eligió el dueño =====
final class Emergencia {
    private Emergencia() {}
    static final String[][] URGENCIAS = {
            {"🚑", "Ambulancia", "SAMU", "131"},
            {"🚓", "Carabineros", "Policía", "133"},
            {"🚒", "Bomberos", "Incendios y rescate", "132"},
            {"🕵️", "PDI", "Investigaciones", "134"},
            {"🌲", "CONAF", "Incendios forestales", "130"},
            {"⚓", "Armada", "Rescate en el mar", "137"},
            {"⛰️", "Socorro Andino", "Rescate en montaña", "136"},
            {"👧", "Fono Niños", "Maltrato infantil", "147"},
            {"🏠", "Fono Familia", "Violencia en la familia", "149"},
            {"🚁", "Rescate aéreo", "Fuerza Aérea", "138"},
            {"☠️", "Toxicología CITUC", "Intoxicaciones", "+56 2 2635 3800"}};
    static final String[][] AYUDA = {
            {"📞", "Fono Drogas", "Drogas y alcohol", "1412"},
            {"💜", "Violencia contra la mujer", "Orientación y apoyo", "1455"},
            {"🤝", "Prevención del suicidio", "Ayuda en crisis", "*4141"},
            {"⚕️", "Salud Responde", "Orientación en salud", "600 360 7777"},
            {"🔒", "Denuncia Seguro", "Denuncia anónima", "*4242"},
            {"👴", "Fono Mayor", "Personas mayores", "800 400 035"},
            {"🦊", "SAG", "Animales silvestres heridos", "2 2345 1100"}};

    /** Nombre del servicio si el número es de emergencia o ayuda en Chile (con o sin +56), o null. */
    static String nombre(String numero) {
        String n = clave(numero);
        if (n.isEmpty()) return null;
        for (String[][] lista : new String[][][]{URGENCIAS, AYUDA})
            for (String[] x : lista) if (clave(x[3]).equals(n)) return x[1];
        return null;
    }

    private static String clave(String numero) {
        if (numero == null) return "";
        String n = numero.replaceAll("[^0-9*+]", "");
        return n.startsWith("+56") ? n.substring(3) : n;
    }
}
