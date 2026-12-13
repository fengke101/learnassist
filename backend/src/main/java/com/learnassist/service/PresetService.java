package com.learnassist.service;

import com.learnassist.model.dto.PresetPackage;
import com.learnassist.model.dto.PresetSaveDTO;
import com.learnassist.model.vo.PresetVO;

import java.util.List;

/**
 * 对话预设（人设）。
 *
 * <p>人设只包含说话风格与引导方式，不绑定模型参数，也不绑定工具集——
 * 采样参数在导出的包里单独放 modelParams。
 * 系统提示词固定在提示组装层，不对外开放。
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

    /* ==================== 创意工坊 ==================== */

    /** 已发布的预设包，按安装次数排序。mine 字段标出哪些是当前用户自己的 */
    List<PresetVO> market(Long userId);

    /** 导出一个预设为可分享的包 */
    PresetPackage exportPackage(Long id, Long userId);

    /** 导入一个包，落成当前用户自己的一份预设 */
    PresetVO importPackage(PresetPackage pkg, Long userId);

    /** 发布 / 取消发布自己的预设 */
    PresetVO publish(Long id, boolean published, Long userId);
}
