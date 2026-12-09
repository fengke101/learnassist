package com.learnassist.model.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class HelpFeedbackDTO {

    @NotNull(message = "缺少消息 id")
    private Long messageId;

    /** true = 这次我独立想通了；false = 还是没懂 */
    @NotNull(message = "请选择是否有帮助")
    private Boolean helpful;

    private String note;
}
