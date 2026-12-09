package com.learnassist.support.doc;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 概念标签抽取。
 *
 * <p>用 n-gram 统计而不是 LLM：抽取发生在解析阶段，每份文档要跑几十次，
 * 走 LLM 既慢又贵，而且失败会让解析整体失败。n-gram 零成本、零延迟、不会挂。
 *
 * <p>质量肯定不如 LLM，但足以支撑「这个概念在哪些资料里出现过」这种粗粒度关联。
 * 想升级成 LLM 抽取时，替换本类即可，接口不变。
 */
@Component
public class ConceptExtractor {

    /** 句读与标点，先切掉 */
    private static final Pattern SPLIT = Pattern.compile(
            "[\\s\\p{Punct}，。？！、；：\u201c\u201d\u2018\u2019（）【】《》]+");

    /** 高频虚词，出现在概念里没有意义 */
    private static final Set<String> STOP = Set.of(
            "我们", "你们", "他们", "这个", "那个", "这些", "那些", "一个", "一种",
            "可以", "所以", "因为", "但是", "如果", "就是", "不是", "没有", "已经",
            "通过", "进行", "以及", "或者", "而且", "因此", "这样", "那样", "什么",
            "怎么", "如何", "需要", "应该", "可能", "比如", "例如", "其中", "之后",
            "之前", "同时", "然后", "还是", "也是", "都是", "这种", "那种",
            "第一", "第二", "第三", "一下", "一些", "非常", "比较", "主要", "基本");

    /** 单块最多保留几个概念 */
    private static final int MAX_CONCEPTS = 6;

    /**
     * 从一段文本里抽概念。
     *
     * @return 逗号分隔的概念串，抽不到时返回 null
     */
    public String extract(String text) {
        if (text == null || text.length() < 20) {
            return null;
        }

        // 统计 2~4 字的连续片段出现次数
        Map<String, Integer> freq = new HashMap<>();
        for (String segment : SPLIT.split(text)) {
            String s = segment.trim();
            if (s.length() < 2) {
                continue;
            }
            for (int n = 2; n <= 4; n++) {
                for (int i = 0; i + n <= s.length(); i++) {
                    String gram = s.substring(i, i + n);
                    if (STOP.contains(gram)) {
                        continue;
                    }
                    freq.merge(gram, 1, Integer::sum);
                }
            }
        }

        // 候选门槛：出现 ≥2 次；两字词额外要求 ≥3 次，
        // 因为两字片段最容易切出「到就绪」这种跨词垃圾
        List<String> ranked = new ArrayList<>(freq.entrySet().stream()
                .filter(e -> e.getValue() >= (e.getKey().length() == 2 ? 3 : 2))
                .sorted(Comparator
                        .comparingInt((Map.Entry<String, Integer> e) -> e.getValue() * e.getKey().length())
                        .reversed())
                .map(Map.Entry::getKey)
                .toList());

        // 只保留最长的那个："就绪队列" 与 "就绪" 留前者，"时间片轮转" 与 "时间片" 同理
        List<String> picked = new ArrayList<>();
        for (String candidate : ranked) {
            boolean covered = false;
            for (int i = picked.size() - 1; i >= 0; i--) {
                String existing = picked.get(i);
                if (existing.contains(candidate)) {
                    // 已有更长的，丢掉候选
                    covered = true;
                    break;
                }
                if (candidate.contains(existing)) {
                    // 候选更长，顶掉已选的短词
                    picked.remove(i);
                }
            }
            if (!covered) {
                picked.add(candidate);
            }
            if (picked.size() >= MAX_CONCEPTS) {
                break;
            }
        }

        return picked.isEmpty() ? null : String.join(",", picked);
    }
}
