package com.learnassist.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.learnassist.model.entity.LlmCallLog;
import org.apache.ibatis.annotations.Mapper;

/** 调用日志 Mapper */
@Mapper
public interface LlmCallLogMapper extends BaseMapper<LlmCallLog> {
}
