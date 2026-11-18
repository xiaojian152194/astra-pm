package com.astra.pm.storage;

import com.astra.pm.common.ApiException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

@Slf4j
public class LocalStorageService implements StorageService {

    private final Path root;

    public LocalStorageService(String dir) {
        this.root = Paths.get(dir).toAbsolutePath().normalize();
        try {
            Files.createDirectories(root);
        } catch (IOException e) {
            log.error("无法创建附件目录 {}", root, e);
        }
    }

    @Override
    public String store(InputStream in, String originalFilename, String contentType, String prefix) {
        String safeName = sanitize(originalFilename);
        String key = (prefix == null || prefix.isBlank() ? "files" : sanitize(prefix))
                + "/" + UUID.randomUUID().toString().replace("-", "") + "-" + safeName;
        Path target = resolve(key);
        try {
            Files.createDirectories(target.getParent());
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            return key;
        } catch (IOException e) {
            throw ApiException.badRequest("文件保存失败：" + e.getMessage());
        }
    }

    @Override
    public InputStream load(String key) {
        try {
            return Files.newInputStream(resolve(key));
        } catch (IOException e) {
            throw ApiException.notFound("文件不存在或已被清理");
        }
    }

    @Override
    public void delete(String key) {
        try {
            Files.deleteIfExists(resolve(key));
        } catch (IOException e) {
            log.warn("删除文件失败 {}: {}", key, e.getMessage());
        }
    }

    @Override
    public String type() {
        return "local";
    }

    private Path resolve(String key) {
        Path p = root.resolve(key).normalize();
        if (!p.startsWith(root)) {
            throw ApiException.badRequest("非法文件路径");
        }
        return p;
    }

    private String sanitize(String name) {
        if (name == null || name.isBlank()) {
            return "file";
        }
        String base = name.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        return base.length() > 120 ? base.substring(base.length() - 120) : base;
    }
}
