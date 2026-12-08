package mx.com.checador.kiosco;

import lombok.RequiredArgsConstructor;
import mx.com.checador.kiosco.dto.UbicacionRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Optional;

/**
 * Zona de checado (geocerca) de una sucursal y cómo se juzga una ubicación contra ella.
 * El celular aplica la misma regla para no dejar checar fuera; aquí se vuelve a medir y lo que
 * cuenta es lo que diga el servidor.
 */
@Component
@RequiredArgsConstructor
public class ZonaChecado {

    public static final String APAGADA = "APAGADA";
    public static final String MARCAR = "MARCAR";
    public static final String BLOQUEAR = "BLOQUEAR";

    public static final String DENTRO = "DENTRO";
    public static final String FUERA = "FUERA";
    public static final String IMPRECISA = "IMPRECISA";

    private final JdbcTemplate jdbc;

    /** Zona activa de la sucursal; vacío si está apagada o sin punto. Requiere la empresa ya fijada. */
    public Optional<Zona> de(Long sucursalId) {
        return jdbc.query("""
                SELECT nombre, latitud, longitud, zona_radio_m, zona_modo
                FROM sucursal
                WHERE sucursal_id = ? AND zona_modo <> 'APAGADA' AND latitud IS NOT NULL
                """, (rs, i) -> new Zona(rs.getString("nombre"), rs.getDouble("latitud"), rs.getDouble("longitud"),
                rs.getInt("zona_radio_m"), rs.getString("zona_modo")), sucursalId).stream().findFirst();
    }

    /**
     * Resultado de medir una ubicación contra la zona:
     * IMPRECISA si el GPS dice que puede fallar más que el radio (no se acusa a nadie por un GPS malo);
     * FUERA si aun restando el margen de error queda más lejos que el radio; si no, DENTRO.
     */
    public static Medicion medir(Zona z, UbicacionRequest u) {
        double metros = KioscoService.distanciaKm(z.latitud(), z.longitud(), u.latitud(), u.longitud()) * 1000;
        double precision = u.precisionM() == null ? 0 : u.precisionM();
        String resultado = precision > z.radioM() ? IMPRECISA
                : metros - precision > z.radioM() ? FUERA
                : DENTRO;
        return new Medicion(resultado, Math.round(metros * 10) / 10.0, z.radioM());
    }

    /** "350 m" o "1.2 km". */
    public static String distanciaTexto(double metros) {
        return metros < 1000 ? Math.round(metros) + " m" : String.format(Locale.ROOT, "%.1f km", metros / 1000);
    }

    public record Zona(String sucursal, double latitud, double longitud, int radioM, String modo) {
    }

    public record Medicion(String resultado, double distanciaM, int radioM) {
    }
}
