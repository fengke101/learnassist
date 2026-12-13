package com.learnassist.support.ai.retrieve;

import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * 纯本地的向量化兜底模型。**不调任何外部 API**，也不引入深度学习框架，
 * 只用特征哈希（hashing trick）+ TF-IDF 加权把文本映射成定长向量。
 *
 * <p>为什么需要它：vector / hybrid 两档检索依赖 document_embedding 里的向量，
 * 而向量原本只能由 scope=EMBED 的外部端点产出。绝大多数用户不会去配这个端点，
 * 于是向量列永远是空的，向量检索名存实亡。有了这一档，向量检索开箱即用。
 *
 * <p><b>这是兜底，不是替代。</b>哈希向量的语义能力远不如真正的嵌入模型：
 * 它只认字面重叠（中文 2-gram / 英文单词），"时间片轮转"和"CPU 调度"这种
 * 不共享字面的同义改写检索不到。用户在设置里配好 EMBED 端点后
 * {@link VectorRetriever} 会优先走外部端点，这里只在"没有端点"或"外部不可用"时接手。
 *
 * <p>维度必须等于 {@code document_embedding.embedding} 的 {@code vector(1536)}。
 * V1__init.sql 已注明：pgvector 的 vector(n) 不支持同一列存不同维度，
 * 维度不一致会直接插入失败，所以这里用常量钉死并做交叉校验。
 */
@Component
public class LocalEmbeddingModel {

    /**
     * 与 {@code document_embedding.embedding vector(1536)} 对齐。
     *
     * <p>任务原议 512 维，但列已经写成 1536，改列要迁移 + 重建 HNSW 索引，
     * 兜底模型没必要为省几 KB 内存动库结构，直接跟随列维度。
     */
    public static final int DIM = 1536;

    /** 写进 document_embedding.model_key，检索时按它隔离——本地向量绝不和外部模型的向量混比 */
    public static final String MODEL_KEY = "local-hashing-v1";

    /** 超长文本截断，避免一次 upload 里某个异常超长块把哈希计算拖慢 */
    private static final int MAX_CHARS = 4000;

    /** 英文里没有区分度的词 */
    private static final Set<String> EN_STOP_WORDS = Set.of(
            "the", "a", "an", "of", "to", "and", "or", "is", "are", "was", "were",
            "be", "been", "being", "in", "on", "at", "for", "with", "that", "this",
            "it", "as", "by", "from", "we", "you", "they", "he", "she", "i",
            "do", "does", "did", "not", "but", "if", "then", "than", "so", "can",
            "will", "would", "should", "could", "have", "has", "had", "there");

    /** 中文高频虚字：两个字都落在这一集合里的 2-gram 认为没有区分度 */
    private static final Set<Character> CJK_STOP_CHARS = Set.of(
            '的', '了', '是', '在', '和', '与', '及', '或', '也', '就', '都', '而', '又',
            '并', '被', '把', '从', '到', '对', '中', '上', '下', '这', '那', '有', '我',
            '你', '他', '她', '它', '们', '之', '其', '所', '以', '为', '于', '个', '不',
            '会', '要', '可', '着', '过', '很', '更', '最', '得', '地', '吗', '呢', '吧',
            '啊', '呀', '给', '让', '还', '只', '则', '若', '如', '因', '故');

    /**
     * 固定平滑 IDF。
     *
     * <p>真实 IDF 要用语料统计（当前用户全部 chunk 现算），但那样写入时和查询时的
     * IDF 会不一样——用户新传一份资料，昨天写好的向量今天就失效了，
     * 而向量列里存的是算完的结果，没法回溯修正。
     *
     * <p>所以这里退成"按特征类型给的固定值"：高频虚词组合降权，其余等权。
     * 一致性优先于精确度，这正是兜底档该做的取舍。
     */
    private static final double IDF_COMMON = 0.35;

    private static final double IDF_NORMAL = 1.0;

    /**
     * 文本 → L2 归一化的单位向量。
     *
     * <p>返回全零数组表示"这段文本算不出向量"（空串、纯标点、纯停用词），
     * 调用方据此降级到关键词检索，而不是拿一个零向量去算余弦。
     */
    public float[] embed(String text) {
        float[] vec = new float[DIM];
        if (text == null || text.isBlank()) {
            return vec;
        }
        Map<String, Integer> termFrequency = tokenize(text);
        if (termFrequency.isEmpty()) {
            return vec;
        }

        for (Map.Entry<String, Integer> entry : termFrequency.entrySet()) {
            double weight = weightOf(entry.getKey(), entry.getValue());
            long hash = hashOf(entry.getKey());
            int index = (int) Math.floorMod(hash, DIM);
            // 有符号哈希：用最高位决定落在维度的正负侧，把碰撞的偏置摊平成噪声
            vec[index] += (float) (((hash >>> 63) == 0L) ? weight : -weight);
        }

        return normalize(vec);
    }

    /** 向量是否退化（算不出任何特征） */
    public static boolean isDegenerate(float[] vec) {
        for (float v : vec) {
            if (v != 0f) {
                return false;
            }
        }
        return true;
    }

    /** float[] → pgvector 的 '[1,2,3]' 字面量（PG 自己转 vector） */
    public static String toPgLiteral(float[] vec) {
        StringBuilder sb = new StringBuilder(vec.length * 12);
        sb.append('[');
        for (int i = 0; i < vec.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            // 归一化后绝大多数分量是 0，直接输出 "0.0" 省掉格式化开销
            sb.append(vec[i] == 0f ? "0" : Float.toString(vec[i]));
        }
        return sb.append(']').toString();
    }

    /* ---------------- 分词 ---------------- */

    /**
     * 切特征：中文按 2-gram，英文/数字按单词。
     *
     * <p>中文不用分词器：引入词库是重依赖，而 2-gram 在检索召回上足够
     * （"时间片轮转" → 时间/间片/片轮/轮转），漏掉的整词由字符重叠兜住。
     */
    private Map<String, Integer> tokenize(String text) {
        Map<String, Integer> tf = new HashMap<>();
        String s = text.length() > MAX_CHARS ? text.substring(0, MAX_CHARS) : text;
        int n = s.length();
        int i = 0;

        while (i < n) {
            char c = s.charAt(i);
            if (isCjk(c)) {
                int j = i;
                while (j < n && isCjk(s.charAt(j))) {
                    j++;
                }
                addCjkGrams(tf, s, i, j);
                i = j;
            } else if (isWordChar(c)) {
                int j = i;
                while (j < n && isWordChar(s.charAt(j))) {
                    j++;
                }
                addWord(tf, s, i, j);
                i = j;
            } else {
                i++;
            }
        }
        return tf;
    }

    /** 连续汉字串：长度 1 存单字，长度 ≥2 存全部 2-gram */
    private void addCjkGrams(Map<String, Integer> tf, String s, int from, int to) {
        if (to - from == 1) {
            bump(tf, "c:" + s.charAt(from));
            return;
        }
        for (int k = from; k < to - 1; k++) {
            bump(tf, "c:" + s.charAt(k) + s.charAt(k + 1));
        }
    }

    private void addWord(Map<String, Integer> tf, String s, int from, int to) {
        if (to - from < 2) {
            // 单字母/单数字没有区分度
            return;
        }
        String word = s.substring(from, to).toLowerCase(java.util.Locale.ROOT);
        bump(tf, "e:" + word);
    }

    private void bump(Map<String, Integer> tf, String key) {
        tf.merge(key, 1, Integer::sum);
    }

    private boolean isCjk(char c) {
        return c >= 0x4E00 && c <= 0x9FFF;
    }

    private boolean isWordChar(char c) {
        return !isCjk(c) && Character.isLetterOrDigit(c);
    }

    /* ---------------- 加权 ---------------- */

    /** TF-IDF 风格权重：次线性词频（1 + ln(tf)）× 固定平滑 IDF */
    private double weightOf(String feature, int count) {
        double tf = 1.0 + Math.log(count);
        return tf * idfOf(feature);
    }

    private double idfOf(String feature) {
        if (feature.startsWith("e:")) {
            return EN_STOP_WORDS.contains(feature.substring(2)) ? IDF_COMMON : IDF_NORMAL;
        }
        String gram = feature.substring(2);
        if (gram.length() == 1) {
            return CJK_STOP_CHARS.contains(gram.charAt(0)) ? IDF_COMMON : IDF_NORMAL;
        }
        boolean allStop = CJK_STOP_CHARS.contains(gram.charAt(0))
                && CJK_STOP_CHARS.contains(gram.charAt(1));
        return allStop ? IDF_COMMON : IDF_NORMAL;
    }

    /* ---------------- 哈希 ---------------- */

    /**
     * FNV-1a 64 位 + splitmix64 finalizer。
     *
     * <p>只用 FNV 时低位分布对短字符串不够均匀，取模到 1536 会偏向某些桶；
     * 末尾这一步混淆把雪崩效应补齐，碰撞分布接近随机。
     */
    private long hashOf(String key) {
        long h = 0xcbf29ce484222325L;
        for (int i = 0; i < key.length(); i++) {
            h ^= key.charAt(i);
            h *= 0x100000001b3L;
        }
        h ^= (h >>> 33);
        h *= 0xff51afd7ed558ccdL;
        h ^= (h >>> 33);
        h *= 0xc4ceb9fe1a85ec53L;
        h ^= (h >>> 33);
        return h;
    }

    /** L2 归一化：归一后余弦相似度就是点积，和 pgvector 的 <=> 口径一致 */
    private float[] normalize(float[] vec) {
        double sum = 0;
        for (float v : vec) {
            sum += (double) v * v;
        }
        if (sum <= 0) {
            return vec;
        }
        float scale = (float) (1.0 / Math.sqrt(sum));
        for (int i = 0; i < vec.length; i++) {
            vec[i] *= scale;
        }
        return vec;
    }
}
