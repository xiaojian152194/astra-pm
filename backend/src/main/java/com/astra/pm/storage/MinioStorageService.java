package com.astra.pm.storage;

import com.astra.pm.common.ApiException;
import io.minio.BucketExistsArgs;
import io.minio.GetObjectArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;

import java.io.InputStream;
import java.util.UUID;

@Slf4j
public class MinioStorageService implements StorageService {

    private final MinioClient client;
    private final String bucket;

    public MinioStorageService(@Value("${astra.storage.minio.endpoint}") String endpoint,
                               @Value("${astra.storage.minio.access-key}") String accessKey,
                               @Value("${astra.storage.minio.secret-key}") String secretKey,
                               @Value("${astra.storage.minio.bucket}") String bucket) {
        this.bucket = bucket;
        this.client = MinioClient.builder().endpoint(endpoint)
                .credentials(accessKey, secretKey).build();
    }

    @PostConstruct
    public void ensureBucket() {
        try {
            if (!client.bucketExists(BucketExistsArgs.builder().bucket(bucket).build())) {
                client.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
                log.info("MinIO bucket 已创建: {}", bucket);
            }
        } catch (Exception e) {
            log.warn("MinIO 初始化失败（附件功能将不可用）: {}", e.getMessage());
        }
    }

    @Override
    public String store(InputStream in, String originalFilename, String contentType, String prefix) {
        String safe = originalFilename == null ? "file" : originalFilename.replaceAll("[\\\\/:*?\"<>|]", "_");
        String key = (prefix == null ? "files" : prefix) + "/"
                + UUID.randomUUID().toString().replace("-", "") + "-" + safe;
        try {
            client.putObject(PutObjectArgs.builder()
                    .bucket(bucket).object(key)
                    .stream(in, -1, 10 * 1024 * 1024)
                    .contentType(contentType == null ? "application/octet-stream" : contentType)
                    .build());
            return key;
        } catch (Exception e) {
            throw ApiException.upstream("对象存储写入失败：" + e.getMessage());
        }
    }

    @Override
    public InputStream load(String key) {
        try {
            return client.getObject(GetObjectArgs.builder().bucket(bucket).object(key).build());
        } catch (Exception e) {
            throw ApiException.notFound("文件不存在：" + e.getMessage());
        }
    }

    @Override
    public void delete(String key) {
        try {
            client.removeObject(RemoveObjectArgs.builder().bucket(bucket).object(key).build());
        } catch (Exception e) {
            log.warn("MinIO 删除失败 {}: {}", key, e.getMessage());
        }
    }

    @Override
    public String type() {
        return "minio";
    }
}
