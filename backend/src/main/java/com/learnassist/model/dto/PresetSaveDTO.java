package com.learnassist.model.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.Map;

@Data
public class PresetSaveDTO {

    @NotBlank(message = "给预设起个名字")
    private String name;

    private String description;

    /** AUTO / L1 / L2 / L3 */
    private String helpLevel;

    /** 覆盖端点参数，如 temperature / max_tokens */
    private Map<String, Object> params;
}
