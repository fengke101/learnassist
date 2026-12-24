package com.learnassist.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.learnassist.common.exception.BizException;
import com.learnassist.common.exception.ErrorCode;
import com.learnassist.mapper.LlmPresetItemMapper;
import com.learnassist.mapper.LlmPresetMapper;
import com.learnassist.model.dto.PresetPackage;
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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PresetServiceImpl extends ServiceImpl<LlmPresetMapper, LlmPreset>
        implements PresetService {

    private static final String SCOPE = "CHAT";

    /** 预设参数里 rules. 前缀的那些属于干预规则，其余是模型采样参数 */
    private static final String RULE_PREFIX = "rules.";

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
                .map(p -> toVO(p, params.getOrDefault(p.getId(), Map.of()), userId))
                .toList();
    }

    @Override
    public PresetVO get(Long id, Long userId) {
        LlmPreset p = getReadable(id, userId);
        return toVO(p, loadParams(id), userId);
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
        p.setVersion("1.0");
        p.setPublished(false);
        p.setInstallCount(0);
        save(p);

        saveParams(p.getId(), dto.getParams());
        return toVO(p, dto.getParams() == null ? Map.of() : dto.getParams(), userId);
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

        return toVO(p, dto.getParams() == null ? Map.of() : dto.getParams(), userId);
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
        p.setVersion("1.0");
        p.setPublished(false);
        p.setInstallCount(0);
        save(p);

        saveParams(p.getId(), params);
        log.info("预设 {} 已克隆为用户 {} 的预设 {}", src.getId(), userId, p.getId());
        return toVO(p, params, userId);
    }

    /* ==================== 创意工坊 ==================== */

    @Override
    public List<PresetVO> market(Long userId) {
        List<LlmPreset> presets = list(Wrappers.<LlmPreset>lambdaQuery()
                .eq(LlmPreset::getScope, SCOPE)
                .eq(LlmPreset::getEnabled, true)
                .eq(LlmPreset::getPublished, true)
                .orderByDesc(LlmPreset::getInstallCount)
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
                .map(p -> toVO(p, params.getOrDefault(p.getId(), Map.of()), userId))
                .toList();
    }

    @Override
    public PresetPackage exportPackage(Long id, Long userId) {
        LlmPreset p = getReadable(id, userId);
        Map<String, Object> params = loadParams(id);

        PresetPackage pkg = new PresetPackage();
        pkg.setCode(p.getCode());
        pkg.setName(p.getName());
        pkg.setDescription(p.getDescription());
        pkg.setAuthor(p.getAuthor() == null ? "匿名" : p.getAuthor());
        pkg.setVersion(p.getVersion() == null ? "1.0" : p.getVersion());
        pkg.setHelpLevel(p.getDefaultHelpLevel() == null ? "AUTO" : p.getDefaultHelpLevel());
        pkg.setPrompt(p.getPrompt());
        pkg.setTags(p.getTags());
        pkg.setSourceId(p.getId());

        // 人设带走 rules.*，采样参数单独放 modelParams：
        // 导入端不用猜前缀，别人分享人设时也能把它们摘掉
        Map<String, Object> modelParams = new LinkedHashMap<>();
        Map<String, Object> rules = new LinkedHashMap<>();
        splitParams(params, modelParams, rules);
        pkg.setModelParams(modelParams);
        pkg.setRules(rules);
        // v1 的 params 字段留空，@JsonInclude 不会把它写进导出的包
        return pkg;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PresetVO importPackage(PresetPackage pkg, Long userId) {
        if (pkg == null || pkg.getName() == null || pkg.getName().isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "这个预设包没有名字，无法导入");
        }
        if (pkg.getFormat() != null
                && !PresetPackage.FORMAT.equals(pkg.getFormat())
                && !PresetPackage.LEGACY_FORMAT.equals(pkg.getFormat())) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "预设包格式不兼容：" + pkg.getFormat()
                            + "，当前支持 " + PresetPackage.FORMAT
                            + "（兼容 " + PresetPackage.LEGACY_FORMAT + "）");
        }

        LlmPreset p = new LlmPreset();
        p.setUserId(userId);
        p.setCode("i" + System.currentTimeMillis()
                + String.format("%03d", ThreadLocalRandom.current().nextInt(1000)));
        p.setName(uniqueName(pkg.getName().trim(), userId));
        p.setDescription(pkg.getDescription());
        p.setScope(SCOPE);
        p.setIsSystem(false);
        p.setEnabled(true);
        p.setDefaultHelpLevel(normalizeLevel(pkg.getHelpLevel()));
        p.setPrompt(pkg.getPrompt());
        p.setAuthor(pkg.getAuthor());
        p.setVersion(pkg.getVersion() == null ? "1.0" : pkg.getVersion());
        p.setPublished(false);
        p.setInstallCount(0);
        p.setTags(pkg.getTags());
        p.setCreatedAt(OffsetDateTime.now());
        save(p);

        Map<String, Object> stored = flattenPackageParams(pkg);
        saveParams(p.getId(), stored);

        // 给来源包累计安装数，失败不影响导入本身
        if (pkg.getSourceId() != null) {
            try {
                baseMapper.update(null, Wrappers.<LlmPreset>lambdaUpdate()
                        .eq(LlmPreset::getId, pkg.getSourceId())
                        .setSql("install_count = install_count + 1"));
            } catch (Exception e) {
                log.debug("预设 {} 安装数累计失败：{}", pkg.getSourceId(), e.getMessage());
            }
        }

        log.info("用户 {} 导入了预设包「{}」→ preset#{}", userId, pkg.getName(), p.getId());
        return toVO(p, stored, userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PresetVO publish(Long id, boolean published, Long userId) {
        LlmPreset p = getEditable(id, userId);
        p.setPublished(published);
        if (p.getAuthor() == null) {
            p.setAuthor("匿名");
        }
        updateById(p);
        return toVO(p, loadParams(id), userId);
    }

    /* ==================== 内部 ==================== */

    /** 同名预设加序号，避免导入后列表里两个「苏格拉底」分不清 */
    private String uniqueName(String base, Long userId) {
        List<LlmPreset> same = list(Wrappers.<LlmPreset>lambdaQuery()
                .eq(LlmPreset::getUserId, userId)
                .eq(LlmPreset::getScope, SCOPE));
        List<String> names = new ArrayList<>(same.stream().map(LlmPreset::getName).toList());
        if (!names.contains(base)) {
            return base;
        }
        for (int i = 2; i < 100; i++) {
            String candidate = base + "（" + i + "）";
            if (!names.contains(candidate)) {
                return candidate;
            }
        }
        return base + "（副本）";
    }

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

    /**
     * 把扁平的预设参数拆成「模型采样参数 + 干预规则」两块。
     *
     * <p>与 {@code ChatServiceImpl#applyPreset} 同一套规则：rules. 前缀的给干预规则，
     * 其余是能直接发进模型请求的采样参数。
     */
    private void splitParams(Map<String, Object> flat,
                             Map<String, Object> modelParams,
                             Map<String, Object> rules) {
        if (flat == null) {
            return;
        }
        flat.forEach((k, v) -> {
            if (k == null) {
                return;
            }
            if (k.startsWith(RULE_PREFIX)) {
                rules.put(k.substring(RULE_PREFIX.length()), v);
            } else {
                modelParams.put(k, v);
            }
        });
    }

    /**
     * 把包里的参数摊平回 llm_preset_item 的扁平 key。
     *
     * <p>兼容 v1 旧包：它的 params 是混装的，rules.* 归规则、其余归采样参数；
     * v2 的显式字段优先于从 v1 params 里猜出来的。
     */
    private Map<String, Object> flattenPackageParams(PresetPackage pkg) {
        Map<String, Object> modelParams = new LinkedHashMap<>();
        Map<String, Object> rules = new LinkedHashMap<>();

        if (pkg.getParams() != null) {
            splitParams(pkg.getParams(), modelParams, rules);
        }
        if (pkg.getModelParams() != null) {
            modelParams.putAll(pkg.getModelParams());
        }
        if (pkg.getRules() != null) {
            rules.putAll(pkg.getRules());
        }

        Map<String, Object> stored = new LinkedHashMap<>(modelParams);
        rules.forEach((k, v) -> stored.put(RULE_PREFIX + k, v));
        return stored;
    }

    private PresetVO toVO(LlmPreset p, Map<String, Object> params, Long userId) {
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
        vo.setAuthor(p.getAuthor());
        vo.setVersion(p.getVersion() == null ? "1.0" : p.getVersion());
        vo.setPublished(Boolean.TRUE.equals(p.getPublished()));
        vo.setInstallCount(p.getInstallCount() == null ? 0 : p.getInstallCount());
        vo.setTags(p.getTags());
        vo.setMine(Objects.equals(p.getUserId(), userId));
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
            // 避免 double/long 三元数值提升把整数变成 Double（max_tokens 等必须是整数）
            if (v.contains(".")) {
                return Double.parseDouble(v);
            }
            return Long.parseLong(v);
        } catch (NumberFormatException e) {
            return v;
        }
    }
}
