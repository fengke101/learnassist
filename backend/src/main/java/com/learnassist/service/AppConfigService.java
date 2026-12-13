package com.learnassist.service;

/**
 * app_config 读写。读写两端共用同一套 jsonb 结构，避免控制器与解析器各解析一遍。
 */
public interface AppConfigService {

    /** 读一个字符串配置项；不存在或为空返回 null */
    String getString(String key);

    /** 写一个字符串配置项，不存在则插入 */
    void putString(String key, String value, String description);
}
