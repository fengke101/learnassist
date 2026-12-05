package com.learnassist.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.learnassist.model.entity.ReviewItem;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ReviewItemMapper extends BaseMapper<ReviewItem> {
}
