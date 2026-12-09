package com.learnassist.support.doc;

import com.learnassist.common.exception.BizException;
import com.learnassist.common.exception.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

/**
 * 本地文件存储。
 *
 * <p>首版直接落磁盘，key 形如 {userId}/{uuid}.{ext}。
 * 换成 MinIO 只需替换本类，storageKey 的语义不变。
 */
@Slf4j
@Component
public class LocalFileStorage {

    private final Path root;

    public LocalFileStorage(@Value("${learnassist.storage.root:./data/uploads}") String rootDir) {
        this.root = Paths.get(rootDir).toAbsolutePath().normalize();
        try {
            Files.createDirectories(root);
        } catch (Exception e) {
            throw new IllegalStateException("无法创建存储目录 " + root, e);
        }
        log.info("本地存储根目录：{}", root);
    }

    /** 保存并返回 storageKey */
    public String store(Long userId, MultipartFile file, String ext) {
        String key = userId + "/" + UUID.randomUUID() + (ext.isEmpty() ? "" : "." + ext);
        Path target = resolve(key);
        try {
            Files.createDirectories(target.getParent());
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
            return key;
        } catch (Exception e) {
            throw new BizException(ErrorCode.DOC_PARSE_FAILED, "保存文件失败：" + e.getMessage());
        }
    }

    public Path resolve(String key) {
        if (key == null || key.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "文件路径为空");
        }
        Path p = root.resolve(key).normalize();
        // 防目录穿越
        if (!p.startsWith(root)) {
            throw new BizException(ErrorCode.FORBIDDEN, "非法的文件路径");
        }
        return p;
    }

    public void delete(String key) {
        try {
            Files.deleteIfExists(resolve(key));
        } catch (Exception e) {
            log.warn("删除文件失败 {}：{}", key, e.getMessage());
        }
    }
}
