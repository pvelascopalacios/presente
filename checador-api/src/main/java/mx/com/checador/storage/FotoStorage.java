package mx.com.checador.storage;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.Delete;
import software.amazon.awssdk.services.s3.model.DeleteObjectsRequest;
import software.amazon.awssdk.services.s3.model.ObjectIdentifier;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

import java.net.URI;
import java.time.Duration;
import java.util.List;

/**
 * Fotos de evidencia en S3 (MinIO en local). Las llaves no se exponen: el panel recibe
 * una URL firmada que vence en pocos minutos.
 */
@Slf4j
@Component
public class FotoStorage implements ApplicationRunner {

    private final S3Properties props;
    private final S3Client s3;
    private final S3Presigner presigner;

    public FotoStorage(S3Properties props) {
        this.props = props;
        AwsCredentialsProvider cred = props.accessKey() == null || props.accessKey().isBlank()
                ? DefaultCredentialsProvider.create()
                : StaticCredentialsProvider.create(AwsBasicCredentials.create(props.accessKey(), props.secretKey()));
        S3Configuration conf = S3Configuration.builder().pathStyleAccessEnabled(props.pathStyle()).build();
        Region region = Region.of(props.region());

        var s3b = S3Client.builder().region(region).credentialsProvider(cred).serviceConfiguration(conf);
        var preb = S3Presigner.builder().region(region).credentialsProvider(cred).serviceConfiguration(conf);
        if (props.endpoint() != null && !props.endpoint().isBlank()) {
            s3b.endpointOverride(URI.create(props.endpoint()));
        }
        // Los links firmados los abre el navegador: llevan la dirección pública (en Docker difiere de la interna).
        String publico = props.endpointPublico() != null && !props.endpointPublico().isBlank()
                ? props.endpointPublico()
                : props.endpoint();
        if (publico != null && !publico.isBlank()) {
            preb.endpointOverride(URI.create(publico));
        }
        this.s3 = s3b.build();
        this.presigner = preb.build();
    }

    /** En desarrollo crea el bucket si no existe. */
    @Override
    public void run(ApplicationArguments args) {
        if (!props.crearBucket()) {
            return;
        }
        try {
            s3.headBucket(HeadBucketRequest.builder().bucket(props.bucket()).build());
        } catch (NoSuchBucketException e) {
            s3.createBucket(CreateBucketRequest.builder().bucket(props.bucket()).build());
            log.info("Bucket {} creado", props.bucket());
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                s3.createBucket(CreateBucketRequest.builder().bucket(props.bucket()).build());
                log.info("Bucket {} creado", props.bucket());
            } else {
                log.warn("No se pudo verificar el bucket {}: {}", props.bucket(), e.getMessage());
            }
        } catch (Exception e) {
            log.warn("S3/MinIO no disponible ({}). Las checadas con foto fallarán hasta que esté arriba.", e.getMessage());
        }
    }

    public void guardarJpeg(String llave, byte[] contenido) {
        s3.putObject(PutObjectRequest.builder()
                        .bucket(props.bucket())
                        .key(llave)
                        .contentType("image/jpeg")
                        .build(),
                RequestBody.fromBytes(contenido));
    }

    /** Contenido de una foto; vacío si la llave no existe (por ejemplo, ya se depuró). */
    public java.util.Optional<byte[]> leer(String llave) {
        if (llave == null) {
            return java.util.Optional.empty();
        }
        try {
            return java.util.Optional.of(s3.getObjectAsBytes(GetObjectRequest.builder()
                    .bucket(props.bucket()).key(llave).build()).asByteArray());
        } catch (software.amazon.awssdk.services.s3.model.NoSuchKeyException e) {
            return java.util.Optional.empty();
        }
    }

    /** Borra fotos en lotes de 1,000 (límite de S3). Una llave que ya no existe no es error. */
    public void borrar(List<String> llaves) {
        for (int i = 0; i < llaves.size(); i += 1000) {
            List<ObjectIdentifier> lote = llaves.subList(i, Math.min(i + 1000, llaves.size())).stream()
                    .map(k -> ObjectIdentifier.builder().key(k).build())
                    .toList();
            s3.deleteObjects(DeleteObjectsRequest.builder()
                    .bucket(props.bucket())
                    .delete(Delete.builder().objects(lote).quiet(true).build())
                    .build());
        }
    }

    public String urlTemporal(String llave, Duration vigencia) {
        if (llave == null) {
            return null;
        }
        GetObjectPresignRequest req = GetObjectPresignRequest.builder()
                .signatureDuration(vigencia)
                .getObjectRequest(GetObjectRequest.builder().bucket(props.bucket()).key(llave).build())
                .build();
        return presigner.presignGetObject(req).url().toString();
    }
}
