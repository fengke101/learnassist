package com.learnassist.model.vo;

import lombok.Data;

import java.util.List;
import java.util.Map;

/** 连接测试结果 */
@Data
public class ConnectionTestVO {

    private Boolean ok;
    private Integer latencyMs;
    private List<String> models;
    private Integer tokenIn;
    private Integer tokenOut;
    private Double costEstimate;
    /** 能力探测：stream / jsonMode / systemRole / toolCall */
    private Map<String, Boolean> capabilities;
}
