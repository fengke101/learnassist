package com.learnassist.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.learnassist.common.exception.BizException;
import com.learnassist.common.exception.ErrorCode;
import com.learnassist.mapper.LlmPresetItemMapper;
import com.learnassist.mapper.LlmPresetMapper;
import com.learnassist.model.dto.PresetSaveDTO;
import com.learnassist.model.entity.LlmPreset;
import com.learnassist.model.entity.LlmPresetItem;
import com.learnassist.model.vo.PresetVO;
import com.learnassist.service.PresetService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PresetServiceImpl extends ServiceImpl<LlmPresetMapper, LlmPreset>
        implements PresetService {

    private static final String SCOPE = "CHAT";

    private final LlmPresetItemMapper itemMapper;

    @Override
    public List<PresetVO> list(Long userId) {
        List<LlmPreset> presets = list(Wrappers.<LlmPreset>lambdaQuery()
                .and(w -> w.isNull(LlmPreset::getUserId).or().eq(LlmPreset::getUserId, userId))
                .eq(LlmPreset::getScope, SCOPE)
                .eq(LlmPreset::getEnabled, true)
                .orderByAsc(LlmPreset::getIsSystem)
                .orderByAsc(LlmPreset::getId));

        if (presets.isEmpty()) {
            return List.of();
        }

        List<Long> ids = presets.stream().map(LlmPreset::getId).toList();
        Map<Long, Map<String, Object>> params = itemMapper.selectList(
                        Wrappers.<LlmPresetItem>lambdaQuery().in(LlmPresetItem::getPresetId, ids))
                .stream()
                .collect(Collectors.groupingBy(LlmPresetItem::getPresetId,
                        Collectors.toMap(LlmPresetItem::getParamCode,
                                i -> coerce(i.getValueText()), (a, b) -> a)));

        return presets.stream()
                .map(p -> toVO(p, params.getOrDefault(p.getId(), Map.of())))
                .toList();
    }

    @Override
    public PresetVO get(Long id, Long userId) {
        LlmPreset p = getReadable(id, userId);
        return toVO(p, loadParams(id));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PresetVO create(PresetSaveDTO dto, Long userId) {
        LlmPreset p = new LlmPreset();
        p.setUserId(userId);
        p.setCode("u" + System.currentTimeMillis());
        p.setName(dto.getName().trim());
        p.setDescription(dto.getDescription());
        p.setScope(SCOPE);
        p.setIsSystem(false);
        p.setEnabled(true);
        p.setDefaultHelpLevel(normalizeLevel(dto.getHelpLevel()));
        p.setPrompt(dto.getPrompt());
        p.setCreatedAt(OffsetDateTime.now());
        save(p);

        saveParams(p.getId(), dto.getParams());
        return toVO(p, dto.getParams() == null ? Map.of() : dto.getParams());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PresetVO update(Long id, PresetSaveDTO dto, Long userId) {
        LlmPreset p = getEditable(id, userId);
        p.setName(dto.getName().trim());
        p.setDescription(dto.getDescription());
        p.setDefaultHelpLevel(normalizeLevel(dto.getHelpLevel()));
        p.setPrompt(dto.getPrompt());
        updateById(p);

        itemMapper.delete(Wrappers.<LlmPresetItem>lambdaQuery()
                .eq(LlmPresetItem::getPresetId, id));
        saveParams(id, dto.getParams());

        return toVO(p, dto.getParams() == null ? Map.of() : dto.getParams());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void remove(Long id, Long userId) {
        LlmPreset p = getEditable(id, userId);
        itemMapper.delete(Wrappers.<LlmPresetItem>lambdaQuery()
                .eq(LlmPresetItem::getPresetId, p.getId()));
        removeById(p.getId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PresetVO clone(Long id, Long userId) {
        LlmPreset src = getReadable(id, userId);
        Map<String, Object> params = loadParams(src.getId());

        LlmPreset p = new LlmPreset();
        p.setUserId(userId);
        p.setCode("u" + System.currentTimeMillis());
        p.setName(src.getName() + " 副本");
        p.setDescription(src.getDescription());
        p.setScope(SCOPE);
        p.setIsSystem(false);
        p.setEnabled(true);
        p.setDefaultHelpLevel(src.getDefaultHelpLevel());
        p.setPrompt(src.getPrompt());
        p.setCreatedAt(OffsetDateTime.now());
        save(p);

        saveParams(p.getId(), params);
        log.info("预设 {} 已克隆为用户 {} 的预设 {}", src.getId(), userId, p.getId());
        return toVO(p, params);
    }

    /* ==================== 内部 ==================== */

    private LlmPreset getReadable(Long id, Long userId) {
        LlmPreset p = getById(id);
        if (p == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "预设不存在");
        }
        boolean system = Boolean.TRUE.equals(p.getIsSystem());
        if (!system && !Objects.equals(p.getUserId(), userId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权访问该预设");
        }
        return p;
    }

    private LlmPreset getEditable(Long id, Long userId) {
        LlmPreset p = getReadable(id, userId);
        if (Boolean.TRUE.equals(p.getIsSystem())) {
            throw new BizException(ErrorCode.FORBIDDEN,
                    "内置预设不能直接修改，请先复制一份");
        }
        return p;
    }

    private Map<String, Object> loadParams(Long presetId) {
        return itemMapper.selectList(Wrappers.<LlmPresetItem>lambdaQuery()
                        .eq(LlmPresetItem::getPresetId, presetId))
                .stream()
                .collect(Collectors.toMap(LlmPresetItem::getParamCode,
                        i -> coerce(i.getValueText()), (a, b) -> a,
                        LinkedHashMap::new));
    }

    private void saveParams(Long presetId, Map<String, Object> params) {
        if (params == null || params.isEmpty()) {
            return;
        }
        params.forEach((k, v) -> {
            if (k == null || k.isBlank() || v == null) {
                return;
            }
            LlmPresetItem item = new LlmPresetItem();
            item.setPresetId(presetId);
            item.setParamCode(k);
            item.setValueText(String.valueOf(v));
            itemMapper.insert(item);
        });
    }

    private PresetVO toVO(LlmPreset p, Map<String, Object> params) {
        PresetVO vo = new PresetVO();
        vo.setId(p.getId());
        vo.setCode(p.getCode());
        vo.setName(p.getName());
        vo.setDescription(p.getDescription());
        vo.setHelpLevel(p.getDefaultHelpLevel() == null ? "AUTO" : p.getDefaultHelpLevel());
        vo.setIsSystem(p.getIsSystem());
        vo.setEditable(!Boolean.TRUE.equals(p.getIsSystem()));
        vo.setPrompt(p.getPrompt());
        vo.setParams(params);
        return vo;
    }

    private String normalizeLevel(String level) {
        if (level == null || level.isBlank()) {
            return "AUTO";
        }
        String up = level.toUpperCase();
        return switch (up) {
            case "L1", "L2", "L3" -> up;
            default -> "AUTO";
        };
    }

    /** 与 ParamMerger 保持一致的字符串类型推断 */
    private Object coerce(String raw) {
        if (raw == null) {
            return null;
        }
        String v = raw.trim();
        if ("true".equalsIgnoreCase(v)) {
            return Boolean.TRUE;
        }
        if ("false".equalsIgnoreCase(v)) {
            return Boolean.FALSE;
        }
        try {
            return v.contains(".") ? Double.parseDouble(v) : Long.parseLong(v);
        } catch (NumberFormatException e) {
            return v;
        }
    }
}
