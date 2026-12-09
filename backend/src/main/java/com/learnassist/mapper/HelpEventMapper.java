package com.learnassist.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.learnassist.model.entity.HelpEvent;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface HelpEventMapper extends BaseMapper<HelpEvent> {

    /**
     * 按天聚合干预效果。
     *
     * <p>三个指标构成「理解度曲线」：
     * <ul>
     *   <li>total      —— 当天给了多少次帮助</li>
     *   <li>helpful    —— 用户反馈「这次想通了」的次数</li>
     *   <li>resolved   —— 后续复习自测真的独立做对的次数</li>
     * </ul>
     *
     * <p>关键看 resolved / total：它回答的是「帮了之后真的学会了吗」，
     * 而不是「帮了多少次」。后者只能说明用得勤。
     *
     * <p>用 FILTER 子句而不是 CASE WHEN，PG 原生支持且更清晰。
     *
     * <p>必须显式 {@code AT TIME ZONE 'Asia/Shanghai'}：created_at 是 timestamptz，
     * 直接 date() 会按数据库会话时区（通常是 UTC）切日，
     * 与 JVM 的东八区对不上，导致「今天有 19 条记录，按天查却全是 0」。
     */
    @Select("""
            SELECT to_char((created_at AT TIME ZONE 'Asia/Shanghai')::date, 'MM/DD') AS "date",
                   count(*)::int AS "total",
                   count(*) FILTER (WHERE helpful IS TRUE)::int AS "helpful",
                   count(*) FILTER (WHERE resolved_independently IS TRUE)::int AS "resolved",
                   count(*) FILTER (WHERE level = 'L1')::int AS "l1",
                   count(*) FILTER (WHERE level = 'L2')::int AS "l2",
                   count(*) FILTER (WHERE level = 'L3')::int AS "l3"
            FROM help_event
            WHERE user_id = #{userId}
              AND created_at >= now() - (#{days} || ' days')::interval
            GROUP BY (created_at AT TIME ZONE 'Asia/Shanghai')::date
            ORDER BY (created_at AT TIME ZONE 'Asia/Shanghai')::date
            """)
    List<Map<String, Object>> dailyEffect(@Param("userId") Long userId, @Param("days") int days);

    /**
     * 找「复习项对应的那次帮助」。
     *
     * <p>路径：review_item.chunk_id → message_citation.chunk_id → message(ASSISTANT) → help_event。
     * 也就是：这个知识点来自哪个知识块，哪个回答引用过那个知识块，
     * 那条回答当时给了几级帮助。这条链路串起来，独立复现率才有意义。
     *
     * <p>chunkId 为空时退化成「该用户最近一条尚未回填的干预」——
     * 种子数据与手工建的复习项没有 chunk 关联，宽松匹配总比永远匹配不上好。
     */
    @Select("""
            <script>
            SELECT he.id
            FROM help_event he
            <if test="chunkId != null">
              JOIN message m ON m.id = he.message_id
              JOIN message_citation mc ON mc.message_id = m.id
            </if>
            WHERE he.user_id = #{userId}
              AND he.resolved_independently IS NULL
            <if test="chunkId != null">
              AND mc.chunk_id = #{chunkId}
              AND m.role = 'ASSISTANT'
            </if>
            ORDER BY he.id DESC
            LIMIT 1
            </script>
            """)
    Long findEventForReview(@Param("userId") Long userId, @Param("chunkId") Long chunkId);

    /** 总体统计：累计干预、反馈率、独立复现率 */
    @Select("""
            SELECT count(*)::int AS "total",
                   count(*) FILTER (WHERE helpful IS TRUE)::int AS "helpful",
                   count(*) FILTER (WHERE resolved_independently IS TRUE)::int AS "resolved",
                   count(*) FILTER (WHERE resolved_independently IS FALSE)::int AS "failed"
            FROM help_event
            WHERE user_id = #{userId}
            """)
    Map<String, Object> summary(@Param("userId") Long userId);
}
