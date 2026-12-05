package com.learnassist.support.llm.crypto;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

/**
 * API Key 加解密。对应 llm_endpoint 表的 api_key_cipher / api_key_iv / api_key_tag 三列。
 *
 * <p>为什么拆成三段存：GCM 模式解密需要 IV，校验完整性需要认证标签。
 * 把 IV 和密文拼在一起存虽然可行，但查询时无法单独使用某一段，
 * 拆开存反而更清晰，也方便日后换算法。
 *
 * <p>主密钥来自配置 learnassist.crypto.master-key（Base64 编码的 32 字节）。
 * 生产环境必须配置，开发环境有内置默认值但会打警告。
 */
@Slf4j
@Component
public class ApiKeyCipher {

    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final int IV_LENGTH = 12;
    private static final int TAG_LENGTH_BIT = 128;

    /** 开发默认密钥（Base64 的 32 字节），仅供本地启动，生产必须覆盖 */
    private static final String DEV_KEY = "bGVhcm5hc3Npc3QtZGV2LWtleS0zMmJ5dGVzISEhISE=";

    private final SecretKey key;
    private final SecureRandom random = new SecureRandom();

    public ApiKeyCipher(@Value("${learnassist.crypto.master-key:" + DEV_KEY + "}") String masterKeyBase64) {
        byte[] raw = Base64.getDecoder().decode(masterKeyBase64);
        if (raw.length != 32) {
            throw new IllegalStateException(
                    "learnassist.crypto.master-key 必须是 Base64 编码的 32 字节，当前是 " + raw.length + " 字节");
        }
        this.key = new SecretKeySpec(raw, "AES");
        if (DEV_KEY.equals(masterKeyBase64)) {
            log.warn("正在使用内置的开发用主密钥，生产环境请配置 learnassist.crypto.master-key");
        }
    }

    /** 加密结果，三段分别入列 */
    public record Encrypted(byte[] cipher, byte[] iv, byte[] tag) {
    }

    public Encrypted encrypt(String plainText) {
        if (plainText == null || plainText.isBlank()) {
            throw new IllegalArgumentException("API Key 不能为空");
        }
        try {
            byte[] iv = new byte[IV_LENGTH];
            random.nextBytes(iv);

            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH_BIT, iv));
            byte[] out = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));

            // GCM 的输出末尾 16 字节就是认证标签
            int bodyLen = out.length - TAG_LENGTH_BIT / 8;
            byte[] body = Arrays.copyOfRange(out, 0, bodyLen);
            byte[] tag = Arrays.copyOfRange(out, bodyLen, out.length);
            return new Encrypted(body, iv, tag);
        } catch (Exception e) {
            throw new IllegalStateException("API Key 加密失败", e);
        }
    }

    public String decrypt(byte[] cipherBytes, byte[] iv, byte[] tag) {
        try {
            byte[] combined = new byte[cipherBytes.length + tag.length];
            System.arraycopy(cipherBytes, 0, combined, 0, cipherBytes.length);
            System.arraycopy(tag, 0, combined, cipherBytes.length, tag.length);

            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH_BIT, iv));
            return new String(cipher.doFinal(combined), StandardCharsets.UTF_8);
        } catch (Exception e) {
            // 主密钥变更或数据被篡改都会走到这里，不能把原始异常抛给上层
            throw new IllegalStateException("API Key 解密失败，主密钥可能已变更", e);
        }
    }

    /** 生成展示用掩码，如 sk-****9f2a */
    public String mask(String apiKey) {
        if (apiKey == null || apiKey.length() < 8) {
            return "****";
        }
        return apiKey.substring(0, 3) + "****" + apiKey.substring(apiKey.length() - 4);
    }
}
