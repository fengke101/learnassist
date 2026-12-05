package com.learnassist.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.OffsetDateTime;

/** 待办（对应 todo_item） */
@Data
@TableName("todo_item")
public class TodoItem {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private String title;

    private Boolean done;

    private String source;

    private OffsetDateTime dueAt;

    private OffsetDateTime createdAt;

    private OffsetDateTime updatedAt;
}
