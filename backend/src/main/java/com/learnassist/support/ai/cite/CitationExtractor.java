package com.learnassist.support.ai.cite;

import com.learnassist.support.ai.retrieve.RetrievalHit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 引用归因。
 *
 * <p>模型回答里用 [1][2] 标注它用到了第几条资料，这里把编号映射回真实的
 * chunk，落库到 message_citation，前端据此渲染可点击的证据芯片。
 *
 * <p>模型没标引用时返回空列表——这不算错误，只是这次没有可点击的出处。
 */
@Slf4j
@Component
public class CitationExtractor {

    /** 匹配 [1] / 【2】 / [ 3 ] */
    private static final Pattern PATTERN = Pattern.compile("[\\[【]\\s*(\\d{1,2})\\s*[\\]】]");

    public List<Citation> extract(String answer, List<RetrievalHit> hits) {
        if (answer == null || answer.isBlank() || hits == null || hits.isEmpty()) {
            return List.of();
        }

        Set<Integer> seen = new LinkedHashSet<>();
        Matcher m = PATTERN.matcher(answer);
        while (m.find()) {
            try {
                seen.add(Integer.parseInt(m.group(1)));
            } catch (NumberFormatException ignored) {
                // 超长数字不是引用编号
            }
        }

        List<Citation> out = new ArrayList<>();
        int seq = 0;
        for (Integer idx : seen) {
            if (idx < 1 || idx > hits.size()) {
                continue;
            }
            RetrievalHit hit = hits.get(idx - 1);
            Citation c = new Citation();
            c.setIndex(idx);
            c.setChunkId(hit.getChunkId());
            c.setDocumentId(hit.getDocumentId());
            c.setDocTitle(hit.getDocTitle());
            c.setAnchorText(hit.anchor());
            out.add(c);
            seq++;
            if (seq >= 5) {
                // 一条回答挂太多芯片反而干扰阅读
                break;
            }
        }

        log.debug("引用归因：回答里出现 {} 个编号，成功映射 {} 条", seen.size(), out.size());
        return out;
    }
}
