package com.learnassist.service;

import java.util.List;
import java.util.Map;

public interface StatsService {

    /** 工作台/统计页顶部的四个数字 */
    Map<String, Object> overview(Long userId, String range);

    /** 统计页完整数据：趋势、掌握度、消耗 */
    Map<String, Object> detail(Long userId, String range);

    /** 理解度曲线：按天的干预次数与独立复现率 */
    Map<String, Object> understanding(Long userId, String range);
}