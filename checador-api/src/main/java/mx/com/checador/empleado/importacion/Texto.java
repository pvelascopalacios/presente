package mx.com.checador.empleado.importacion;

import java.text.Normalizer;
import java.util.Collection;
import java.util.Locale;

/** Comparaciones de texto tolerantes: sin acentos, sin mayúsculas y con espacios simples. */
final class Texto {

    private Texto() {
    }

    static String normalizar(String s) {
        if (s == null) {
            return "";
        }
        String sinAcentos = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return sinAcentos.toLowerCase(Locale.ROOT).trim().replaceAll("\\s+", " ");
    }

    static boolean vacio(String s) {
        return s == null || s.isBlank();
    }

    /** El nombre más parecido de la lista, si se parece lo suficiente; si no, null. */
    static String parecido(String buscado, Collection<String> opciones) {
        String b = normalizar(buscado);
        String mejor = null;
        int mejorDistancia = Integer.MAX_VALUE;
        for (String o : opciones) {
            String n = normalizar(o);
            int d = (n.contains(b) || b.contains(n)) && !b.isEmpty() ? 1 : distancia(b, n);
            if (d < mejorDistancia) {
                mejorDistancia = d;
                mejor = o;
            }
        }
        int tope = Math.max(2, b.length() / 3);
        return mejorDistancia <= tope ? mejor : null;
    }

    private static int distancia(String a, String b) {
        int[] previa = new int[b.length() + 1];
        int[] actual = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            previa[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            actual[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int costo = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                actual[j] = Math.min(Math.min(actual[j - 1] + 1, previa[j] + 1), previa[j - 1] + costo);
            }
            int[] t = previa;
            previa = actual;
            actual = t;
        }
        return previa[b.length()];
    }
}
