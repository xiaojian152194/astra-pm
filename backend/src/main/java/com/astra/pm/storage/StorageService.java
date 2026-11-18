package com.astra.pm.storage;

import java.io.InputStream;

public interface StorageService {

    /**
     * 保存文件并返回存储键（相对路径/ObjectName）。
     */
    String store(InputStream in, String originalFilename, String contentType, String prefix);

    InputStream load(String key);

    void delete(String key);

    String type();
}
