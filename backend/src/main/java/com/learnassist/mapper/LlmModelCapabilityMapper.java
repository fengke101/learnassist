package com.learnassist.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.learnassist.model.entity.LlmModelCapability;
import org.apache.ibatis.annotations.Mapper;

/** 模型能力关联 Mapper */
@Mapper
public interface LlmModelCapabilityMapper extends BaseMapper<LlmModelCapability> {
}
