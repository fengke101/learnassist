package com.learnassist.support.doc;

import com.learnassist.service.AppConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * ASR 端点的运行时来源。
 *
 * <p>端点存在 app_config 里、由设置页写入，所以不能在启动时用 {@code @Value} 读死——
 * 那样用户在界面上填完还得重启后端才生效。每次解析时现读一次，
 * 一次音频转写本来就是秒级操作，多一条主键查询可以忽略。
 */
@Component
@RequiredArgsConstructor
public class AsrEndpointHolder {

    /** app_config 里存 ASR 端点的键 */
    public static final String CONFIG_KEY = "ingest.asr-endpoint";

    /** 设置页里对应区块的位置说明，用于解析失败时的提示 */
    public static final String CONFIG_HINT = "模型配置中用途为「语音」的端点（设置页·语音识别里选择）";

    private final AppConfigService appConfigService;

    /**
     * 某用户配置的 ASR 端点：先查该用户的覆盖，没有再回退全局 app_config。
     * 解析音频时按文档所属用户取（多用户互不影响）。
     */
    public String endpoint(Long userId) {
        return appConfigService.getString(CONFIG_KEY, userId);
    }

    /** 全局默认端点（无用户上下文时用；没配返回 null） */
    public String endpoint() {
        return appConfigService.getString(CONFIG_KEY);
    }
}
