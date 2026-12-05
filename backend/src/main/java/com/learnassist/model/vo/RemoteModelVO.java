package com.learnassist.model.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 从厂商拉回来的模型 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class RemoteModelVO {

    private String id;
    private String ownedBy;
    private Integer contextLength;
}
