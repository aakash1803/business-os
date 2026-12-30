package com.businessos.files;

import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import software.amazon.awssdk.services.s3.S3Client;

/**
 * S3 unless told otherwise, so that a deployment never keeps documents on a disk that is lost on
 * the next release.
 */
@Configuration
@Profile("!test")
class FileStorageConfig {

    @Bean
    FileStorage fileStorage(
            @Value("${app.files.storage:s3}") String storage,
            @Value("${app.files.local-dir:}") String localDir,
            @Value("${app.files.bucket:}") String bucket) {
        if ("local".equals(storage) && !localDir.isBlank()) {
            return new LocalFileStorage(Path.of(localDir));
        }
        if ("s3".equals(storage) && !bucket.isBlank()) {
            return new S3FileStorage(S3Client.create(), bucket);
        }
        throw new IllegalStateException(
                "Set FILE_BUCKET for S3 storage, or app.files.storage=local with app.files.local-dir");
    }
}
