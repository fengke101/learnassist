package com.learnassist.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.learnassist.model.entity.LlmParamDef;
import org.apache.ibatis.annotations.Mapper;

/** 参数定义 Mapper */
@Mapper
public interface LlmParamDefMapper extends BaseMapper<LlmParamDef> {
}
