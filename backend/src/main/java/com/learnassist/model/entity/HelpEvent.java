package com.learnassist.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * 干预事件（对应 help_event）。全系统最有价值的一张表：
 * level + rule_hit 说明"给了多少帮助、为什么"，
 * helpful + resolved_independently 说明"有没有真的帮到"。
 */
@Data
@TableName("help_event")
public class HelpEvent {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long messageId;

    private Long reviewItemId;

    private String level;

    private String ruleHit;

    private BigDecimal modelScore;

    private String reason;

    private Boolean helpful;

    private Boolean resolvedIndependently;

    private OffsetDateTime createdAt;
}
