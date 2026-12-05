package com.learnassist.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.learnassist.model.entity.LlmPreset;
import org.apache.ibatis.annotations.Mapper;

/** 参数预设 Mapper */
@Mapper
public interface LlmPresetMapper extends BaseMapper<LlmPreset> {
}
