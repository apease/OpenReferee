package org.openreferee.file;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import org.openreferee.common.OpenRefereeProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;

/** Stores uploaded files in an S3-compatible bucket. Objects are private; downloads go through the API. */
@Service
public class FileStorage {

    private static final Logger log = LoggerFactory.getLogger(FileStorage.class);

    private final S3Client s3;
    private final OpenRefereeProperties.Storage config;

    public FileStorage(OpenRefereeProperties properties) {
        this.config = properties.storage();
        var builder = S3Client.builder()
                .httpClient(UrlConnectionHttpClient.create())
                .region(Region.of(config.region()))
                .forcePathStyle(config.pathStyle())
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(config.accessKey(), config.secretKey())));
        if (config.endpoint() != null && !config.endpoint().isBlank()) {
            builder.endpointOverride(URI.create(config.endpoint()));
        }
        this.s3 = builder.build();
    }

    @EventListener(ApplicationReadyEvent.class)
    void createBucketIfConfigured() {
        if (!config.createBucket()) {
            return;
        }
        try {
            s3.headBucket(b -> b.bucket(config.bucket()));
        } catch (NoSuchBucketException e) {
            s3.createBucket(b -> b.bucket(config.bucket()));
            log.info("Created storage bucket {}", config.bucket());
        }
    }

    public void put(String key, InputStream content, long size, String contentType) throws IOException {
        s3.putObject(
                b -> b.bucket(config.bucket()).key(key).contentType(contentType).contentLength(size),
                RequestBody.fromInputStream(content, size));
    }

    /** Opens a stored object; the caller must close the stream. */
    public ResponseInputStream<GetObjectResponse> get(String key) {
        return s3.getObject(b -> b.bucket(config.bucket()).key(key));
    }

    public void delete(String key) {
        s3.deleteObject(b -> b.bucket(config.bucket()).key(key));
    }
}
