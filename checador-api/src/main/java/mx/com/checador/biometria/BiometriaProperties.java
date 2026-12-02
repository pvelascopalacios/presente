package mx.com.checador.biometria;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "checador.biometria")
public record BiometriaProperties(
        String clave,
        String modelo,
        int dimension,
        double umbralCoincidencia,
        double umbralDudoso,
        double umbralSuplantacion,
        int minPlantillas,
        int maxPlantillas,
        int enrolamientoMinutos) {
}
