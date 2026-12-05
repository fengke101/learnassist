package com.learnassist.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.learnassist.model.entity.LlmCapability;
import org.apache.ibatis.annotations.Mapper;

/** 能力字典 Mapper */
@Mapper
public interface LlmCapabilityMapper extends BaseMapper<LlmCapability> {
}
