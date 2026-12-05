package com.learnassist.service;

import com.learnassist.model.dto.PresetSaveDTO;
import com.learnassist.model.vo.PresetVO;

import java.util.List;

/**
 * 对话预设。
 *
 * <p>预设只影响「帮助强度 + 请求参数」，系统提示词固定在提示组装层，不对外开放。
 */
public interface PresetService {

    /** 系统预设 + 当前用户的预设 */
    List<PresetVO> list(Long userId);

    PresetVO get(Long id, Long userId);

    PresetVO create(PresetSaveDTO dto, Long userId);

    PresetVO update(Long id, PresetSaveDTO dto, Long userId);

    void remove(Long id, Long userId);

    /** 把系统预设克隆成用户自己的，返回新预设 */
    PresetVO clone(Long id, Long userId);
}
