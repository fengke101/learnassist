package com.learnassist.service;

/**
 * app_config 读写。读写两端共用同一套 jsonb 结构，避免控制器与解析器各解析一遍。
 */
public interface AppConfigService {

    /** 读一个字符串配置项；不存在或为空返回 null */
    String getString(String key);

    /** 写一个字符串配置项，不存在则插入 */
    void putString(String key, String value, String description);

    /**
     * 用户级读取：先看 user_config 里该用户有没有覆盖，没有则回退全局 app_config。
     * userId 为 null 时等同 {@link #getString(String)}。
     */
    String getString(String key, Long userId);

    /** 用户级写入：只写 user_config，不影响其它用户（userId 为 null 时写全局） */
    void putString(String key, Long userId, String value, String description);
}
