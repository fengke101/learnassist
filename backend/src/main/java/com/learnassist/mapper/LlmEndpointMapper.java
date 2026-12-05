package com.learnassist.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.learnassist.model.entity.LlmEndpoint;
import org.apache.ibatis.annotations.Mapper;

/** 用户端点 Mapper */
@Mapper
public interface LlmEndpointMapper extends BaseMapper<LlmEndpoint> {
}
