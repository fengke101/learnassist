package com.learnassist.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.learnassist.mapper.DocumentMapper;
import com.learnassist.mapper.MessageMapper;
import com.learnassist.mapper.ReviewItemMapper;
import com.learnassist.model.entity.Document;
import com.learnassist.model.entity.Message;
import com.learnassist.model.entity.ReviewItem;
import com.learnassist.service.StatsService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 统计服务。全部从业务表实时聚合，不维护统计表——
 * 学生数据量小（几十到几百条），实时算比维护一致性更省心。
 */
@Service
@RequiredArgsConstructor
public class StatsServiceImpl implements StatsService {

    /** 必须与 SQL 的 to_char(..., 'MM/DD') 保持一致的补零格式，否则 Map 取不到值 */
    private static final DateTimeFormatter MD = DateTimeFormatter.ofPattern("MM/dd");
    private static final DateTimeFormatter WEEK = DateTimeFormatter.ofPattern("E");

    private final DocumentMapper documentMapper;
    private final MessageMapper messageMapper;
    private final ReviewItemMapper reviewItemMapper;
    private final com.learnassist.mapper.HelpEventMapper helpEventMapper;

    @Override
    public Map<String, Object> overview(Long userId, String range) {
        int days = daysOf(range);
        OffsetDateTime since = OffsetDateTime.now().minusDays(days);

        long newDocs = documentMapper.selectCount(Wrappers.<Document>lambdaQuery()
                .eq(Document::getUserId, userId)
                .ge(Document::getCreatedAt, since));

        long totalChats = messageMapper.selectCount(Wrappers.<Message>lambdaQuery()
                .eq(Message::getRole, "USER")
                .inSql(Message::getConversationId,
                        "select id from conversation where user_id = " + userId));

        // 独立完成率：L1（直接给答案）之外的占比，粗略反映"没靠直给"
        long assistantTotal = messageMapper.selectCount(Wrappers.<Message>lambdaQuery()
                .eq(Message::getRole, "ASSISTANT")
                .inSql(Message::getConversationId,
                        "select id from conversation where user_id = " + userId));
        long assisted = messageMapper.selectCount(Wrappers.<Message>lambdaQuery()
                .eq(Message::getRole, "ASSISTANT")
                .ne(Message::getHelpLevel, "L1")
                .inSql(Message::getConversationId,
                        "select id from conversation where user_id = " + userId));
        int rate = assistantTotal == 0 ? 0 : (int) Math.round(assisted * 100.0 / assistantTotal);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("newDocsThisWeek", newDocs);
        out.put("totalChats", totalChats);
        out.put("independentRate", rate);
        return out;
    }

    @Override
    public Map<String, Object> detail(Long userId, String range) {
        int days = daysOf(range);
        List<Map<String, Object>> trend = buildTrend(userId, days);
        List<Map<String, Object>> mastery = buildMastery(userId);
        List<Map<String, Object>> cost = buildCost(userId, 7);

        BigDecimal totalCost = cost.stream()
                .map(c -> new BigDecimal(String.valueOf(c.get("cost"))))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        long totalTokens = cost.stream()
                .mapToLong(c -> ((Number) c.get("tokens")).longValue()).sum();

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("range", range);
        out.put("overview", overview(userId, range));
        out.put("trend", trend);
        out.put("mastery", mastery);
        out.put("cost", cost);
        out.put("totalCost", totalCost.doubleValue());
        out.put("totalTokens", totalTokens);
        return out;
    }

    @Override
    public Map<String, Object> understanding(Long userId, String range) {
        int days = daysOf(range);

        List<Map<String, Object>> rows = helpEventMapper.dailyEffect(userId, days);

        // 补零：没有干预的日期也要有点，曲线才连续
        Map<String, Map<String, Object>> byDate = new java.util.HashMap<>();
        for (var r : rows) {
            byDate.put(String.valueOf(r.get("date")), r);
        }

        List<Map<String, Object>> points = new ArrayList<>();
        LocalDate today = LocalDate.now();
        for (int i = days - 1; i >= 0; i--) {
            LocalDate d = today.minusDays(i);
            String key = d.format(MD);
            Map<String, Object> row = byDate.get(key);

            int total = row == null ? 0 : ((Number) row.get("total")).intValue();
            int helpful = row == null ? 0 : ((Number) row.get("helpful")).intValue();
            int resolved = row == null ? 0 : ((Number) row.get("resolved")).intValue();

            Map<String, Object> p = new LinkedHashMap<>();
            p.put("date", key);
            p.put("total", total);
            p.put("helpful", helpful);
            p.put("resolved", resolved);
            // 独立复现率：帮过之后真的做对的比例
            p.put("resolvedRate", total == 0 ? 0 : Math.round(resolved * 100.0 / total));
            p.put("helpfulRate", total == 0 ? 0 : Math.round(helpful * 100.0 / total));
            p.put("l1", row == null ? 0 : ((Number) row.get("l1")).intValue());
            p.put("l2", row == null ? 0 : ((Number) row.get("l2")).intValue());
            p.put("l3", row == null ? 0 : ((Number) row.get("l3")).intValue());
            points.add(p);
        }

        Map<String, Object> summary = helpEventMapper.summary(userId);
        int total = summary == null ? 0 : ((Number) summary.get("total")).intValue();
        int helpful = summary == null ? 0 : ((Number) summary.get("helpful")).intValue();
        int resolved = summary == null ? 0 : ((Number) summary.get("resolved")).intValue();

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("range", range);
        out.put("points", points);
        out.put("total", total);
        out.put("helpful", helpful);
        out.put("resolved", resolved);
        out.put("resolvedRate", total == 0 ? 0 : Math.round(resolved * 100.0 / total));
        return out;
    }

    /* ==================== 内部 ==================== */

    /** 按天统计问答情况。没有数据的日期补 0，前端画线才连续 */
    private List<Map<String, Object>> buildTrend(Long userId, int days) {
        List<Message> messages = messageMapper.selectList(Wrappers.<Message>lambdaQuery()
                .inSql(Message::getConversationId,
                        "select id from conversation where user_id = " + userId)
                .ge(Message::getCreatedAt, OffsetDateTime.now().minusDays(days)));

        Map<LocalDate, long[]> byDay = new LinkedHashMap<>();
        for (Message m : messages) {
            if (m.getCreatedAt() == null) {
                continue;
            }
            LocalDate d = m.getCreatedAt().atZoneSameInstant(ZoneId.systemDefault()).toLocalDate();
            long[] slot = byDay.computeIfAbsent(d, k -> new long[3]);
            if ("USER".equals(m.getRole())) {
                slot[0]++;                                  // 提问次数
            } else if ("ASSISTANT".equals(m.getRole())) {
                slot[1]++;                                  // 回答数
                if (!"L1".equals(m.getHelpLevel())) {
                    slot[2]++;                              // 非直答数
                }
            }
        }

        List<Map<String, Object>> out = new ArrayList<>();
        LocalDate today = LocalDate.now();
        for (int i = days - 1; i >= 0; i--) {
            LocalDate d = today.minusDays(i);
            long[] slot = byDay.getOrDefault(d, new long[3]);
            int rate = slot[1] == 0 ? 0 : (int) Math.round(slot[2] * 100.0 / slot[1]);
            Map<String, Object> point = new LinkedHashMap<>();
            point.put("date", d.format(MD));
            point.put("helpCount", slot[0]);
            point.put("independentRate", rate);
            out.add(point);
        }
        return out;
    }

    private List<Map<String, Object>> buildMastery(Long userId) {
        List<ReviewItem> items = reviewItemMapper.selectList(Wrappers.<ReviewItem>lambdaQuery()
                .eq(ReviewItem::getUserId, userId)
                .orderByAsc(ReviewItem::getMastery)
                .last("limit 8"));

        return items.stream().map(r -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", r.getName());
            m.put("subject", r.getSubject());
            m.put("mastery", r.getMastery());
            return m;
        }).toList();
    }

    /** 最近 N 天的消耗。没有 cost_estimate 时按 0 处理 */
    private List<Map<String, Object>> buildCost(Long userId, int days) {
        List<Message> messages = messageMapper.selectList(Wrappers.<Message>lambdaQuery()
                .eq(Message::getRole, "ASSISTANT")
                .inSql(Message::getConversationId,
                        "select id from conversation where user_id = " + userId)
                .ge(Message::getCreatedAt, OffsetDateTime.now().minusDays(days)));

        Map<LocalDate, double[]> byDay = new LinkedHashMap<>();
        for (Message m : messages) {
            if (m.getCreatedAt() == null) {
                continue;
            }
            LocalDate d = m.getCreatedAt().atZoneSameInstant(ZoneId.systemDefault()).toLocalDate();
            double[] slot = byDay.computeIfAbsent(d, k -> new double[2]);
            slot[0] += m.getCostEstimate() == null ? 0 : m.getCostEstimate().doubleValue();
            slot[1] += (m.getTokenIn() == null ? 0 : m.getTokenIn())
                    + (m.getTokenOut() == null ? 0 : m.getTokenOut());
        }

        List<Map<String, Object>> out = new ArrayList<>();
        LocalDate today = LocalDate.now();
        for (int i = days - 1; i >= 0; i--) {
            LocalDate d = today.minusDays(i);
            double[] slot = byDay.getOrDefault(d, new double[2]);
            Map<String, Object> point = new LinkedHashMap<>();
            point.put("day", d.format(WEEK));
            point.put("cost", Math.round(slot[0] * 10000) / 10000.0);
            point.put("tokens", (long) slot[1]);
            out.add(point);
        }
        return out;
    }

    private int daysOf(String range) {
        if (range == null) {
            return 30;
        }
        return switch (range) {
            case "7d" -> 7;
            case "all" -> 90;
            default -> 30;
        };
    }
}