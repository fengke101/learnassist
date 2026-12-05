package com.learnassist.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.learnassist.model.entity.LlmPresetItem;
import org.apache.ibatis.annotations.Mapper;

/** 预设项 Mapper */
@Mapper
public interface LlmPresetItemMapper extends BaseMapper<LlmPresetItem> {
}
