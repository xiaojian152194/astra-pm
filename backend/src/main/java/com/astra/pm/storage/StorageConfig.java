package com.astra.pm.storage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

@Configuration
public class StorageConfig {

    @Bean
    @Primary
    public StorageService storageService(
            @Value("${astra.storage.type:local}") String type,
            @Value("${astra.storage.local-dir:./data/uploads}") String localDir,
            @Value("${astra.storage.minio.endpoint}") String endpoint,
            @Value("${astra.storage.minio.access-key}") String accessKey,
            @Value("${astra.storage.minio.secret-key}") String secretKey,
            @Value("${astra.storage.minio.bucket}") String bucket) {
        if ("minio".equalsIgnoreCase(type)) {
            return new MinioStorageService(endpoint, accessKey, secretKey, bucket);
        }
        return new LocalStorageService(localDir);
    }
}
