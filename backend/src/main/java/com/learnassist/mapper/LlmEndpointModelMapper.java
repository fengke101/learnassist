package com.learnassist.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.learnassist.model.entity.LlmEndpointModel;
import org.apache.ibatis.annotations.Mapper;

/** 端点下可选模型 Mapper */
@Mapper
public interface LlmEndpointModelMapper extends BaseMapper<LlmEndpointModel> {
}
