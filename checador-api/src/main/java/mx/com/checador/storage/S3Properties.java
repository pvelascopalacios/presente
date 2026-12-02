package mx.com.checador.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param endpoint        dirección con la que la API habla con S3/MinIO (en Docker: http://minio:9000).
 * @param endpointPublico dirección que va en los links temporales de las fotos que abre el navegador
 *                        (en Docker: http://localhost:9100). Vacío = la misma que {@code endpoint}.
 */
@ConfigurationProperties(prefix = "checador.s3")
public record S3Properties(String endpoint, String endpointPublico, String region, String bucket, String accessKey,
                           String secretKey, boolean pathStyle, boolean crearBucket) {
}
