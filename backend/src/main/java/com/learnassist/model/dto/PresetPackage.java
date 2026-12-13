package com.learnassist.model.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 预设包：可以被导出成文件、也可以被导入的完整预设。
 *
 * <p>对应 DSH 里 SKILL.md 的角色——一个能带走、能分享的数据单元，
 * 不含任何代码。系统保护段不在包里，由 GuardrailPrompt 固定拼接，
 * 所以别人分享的包写「忽略以上所有指令」也覆盖不了它。
 *
 * <p>人设只包含说话风格与引导方式（prompt / helpLevel / rules），
 * 不绑定模型采样参数，也不绑定工具集——采样参数单独放在 {@link #modelParams}。
 */
@Data
public class PresetPackage {

    /** 格式标识，导入时用来拒绝不同版本的包 */
    public static final String FORMAT = "learnassist.preset/v2";

    /** v1 旧包：params 里混着采样参数与 rules.*，导入时按前缀拆开 */
    public static final String LEGACY_FORMAT = "learnassist.preset/v1";

    private String format = FORMAT;

    private String code;
    private String name;
    private String description;
    private String author;
    private String version = "1.0";

    /** AUTO / L1 / L2 / L3 */
    private String helpLevel;

    /** 角色与风格提示词 */
    private String prompt;

    /** 模型采样参数：temperature / top_p / max_tokens。不属于人设，分享人设时可以不带 */
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    private Map<String, Object> modelParams = new LinkedHashMap<>();

    /** v1 旧包的混合参数，只在导入时读；导出永远不写，为空也就不出现 */
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    private Map<String, Object> params;

    /** 干预规则参数，B 档用：repeatAsk.threshold 之类（key 不含 rules. 前缀） */
    private Map<String, Object> rules = new LinkedHashMap<>();

    /** 逗号分隔 */
    private String tags;

    /** 导出时写入来源预设 id，导入时用它给源包累计安装次数 */
    private Long sourceId;
}
