package com.learnassist.support.doc;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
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
 *
 * <p>n-gram 的天生缺陷是跨词碎片：统计「进程切换」时必然顺带统计到「程切换」，
 * 统计「到达就绪」时必然顺带统计到「到就绪」，只要拼接频次够高就会被当成概念。
 * 因此在统计之后加了三层过滤，只放行踩在词边界上的片段：
 * <ol>
 *   <li>停用词：虚词、指代词、无信息量的高频词出现即丢弃；</li>
 *   <li>边界对齐：片段必须以某个已知术语开头、并且以某个已知术语结尾；</li>
 *   <li>字符与频次阈值：非汉字（纯数字、纯英文缩写）丢弃，三字及以上仍需 2 次。</li>
 * </ol>
 * 边界对齐以 {@link #KNOWN_TERMS} 为锚，所以术语表覆盖不到的领域新词会被漏掉——
 * 这是刻意的保守取舍：漏一个概念只是少一条关联，留一个碎片会污染整个标签空间。
 */
@Component
public class ConceptExtractor {

    /** 句读与标点，先切掉 */
    private static final Pattern SPLIT = Pattern.compile(
            "[\\s\\p{Punct}，。？！、；：\u201c\u201d\u2018\u2019（）【】《》]+");

    /** 纯数字/英文串先整体剥掉：否则「CPU调度」会抽出「U调」，「2024」会抽出「20」 */
    private static final Pattern NON_CHINESE = Pattern.compile("[A-Za-z0-9_+#.\\-]+");

    /** 只由汉字构成的片段才可能是概念 */
    private static final Pattern HAN_ONLY = Pattern.compile("[\\u4e00-\\u9fa5]+");

    /** 停用词：出现即丢弃，不做局部豁免 */
    private static final Set<String> STOP_WORDS = buildStopWords();

    /** 单字成词白名单：这些单字本身是术语，可以独立站在 n-gram 边界上 */
    private static final Set<String> SINGLE_TERMS = Set.copyOf(List.of(
            "类", "栈", "堆", "树", "图", "表", "锁", "值", "键", "码", "流", "块",
            "页", "帧", "包", "域", "层", "段", "位", "序", "队", "量", "元", "集",
            "库", "源", "法", "式", "器", "型", "率", "题", "点", "线", "面", "环",
            "核", "权", "错", "址", "池", "串", "约", "根", "叶"));

    /** 已知多字术语，覆盖操作系统/数据结构/网络/数据库/AI/软件工程的常见概念 */
    private static final Set<String> PHRASE_TERMS = Set.copyOf(List.of(
            // 进程与调度
            "进程", "线程", "调度", "时间片", "轮转", "就绪", "阻塞", "运行", "队列",
            "切换", "上下文", "并发", "并行", "串行", "同步", "异步", "互斥", "死锁",
            "信号量", "临界区", "优先级", "抢占", "吞吐量", "周转", "响应", "作业",
            "内核", "中断", "协程", "锁",
            // 内存与存储
            "内存", "缓存", "虚拟", "地址", "物理", "分页", "分段", "页表", "页面",
            "置换", "缺页", "碎片", "分配", "回收", "引用", "垃圾", "收集", "可达",
            "文件", "目录", "磁盘", "扇区", "分区", "磁道", "存储", "缓冲区",
            // 数据结构与算法
            "算法", "变量", "函数", "对象", "数组", "链表", "节点", "二叉", "平衡",
            "排序", "查找", "哈希", "散列", "冲突", "递归", "迭代", "分治", "贪心",
            "回溯", "剪枝", "复杂度", "空间", "时间", "指针", "结构", "遍历", "插入",
            "删除", "更新", "查询", "索引", "字典", "前缀", "后缀", "堆栈",
            // 网络
            "协议", "分层", "链路", "网络", "传输", "应用", "报文", "交换", "路由",
            "端口", "连接", "套接", "字节", "拥塞", "窗口", "流量", "控制", "握手",
            "重传", "超时", "子网", "掩码", "网关", "域名", "解析", "服务", "客户端",
            "带宽", "延迟", "丢包", "分组", "虚拟网",
            // 数据库
            "数据", "数据库", "关系", "元组", "属性", "主键", "外键", "事务", "隔离",
            "级别", "原子", "一致", "持久", "范式", "冗余", "视图", "触发器", "过程",
            "游标", "执行", "计划", "恢复", "日志", "备份", "复制", "分片",
            // 机器学习与数学
            "模型", "训练", "样本", "特征", "标签", "损失", "梯度", "下降", "反向",
            "传播", "优化", "过拟合", "正则", "分类", "回归", "聚类", "神经", "卷积",
            "池化", "激活", "权重", "偏置", "学习", "批次", "评估", "准确", "召回",
            "精确", "混淆", "矩阵", "方差", "偏差", "均值", "分布", "概率", "期望",
            "假设", "检验", "抽样", "置信", "区间", "向量", "维度", "归一", "过滤",
            // 软件工程
            "需求", "设计", "测试", "用例", "缺陷", "版本", "重构", "模块", "接口",
            "组件", "框架", "部署", "容器", "镜像", "集群", "负载", "均衡", "监控",
            "告警", "权限", "认证", "授权", "加密", "解密", "令牌", "会话", "日志",
            // 通用复合词：只作为边界锚点，让「并发编程」「文件系统」这类组合能落地
            "系统", "编程", "程序", "实现", "开发", "工程", "管理", "机制", "策略",
            "性能", "效率", "资源", "状态", "模式", "架构", "层次", "任务", "请求",
            "结果", "输入", "输出", "参数", "指标", "工具", "平台", "语言", "代码",
            "软件", "硬件", "设备", "用户", "界面", "交互", "功能", "流程", "规则",
            "安全", "成本", "规模", "质量", "标准", "规范", "调试", "文档", "常量",
            "类型", "编码", "解码", "压缩", "序列", "扩展", "可靠", "可用", "分布"));

    /** 已知术语 = 单字 + 多字；既豁免停用词（「对象」含「对」、「就绪」含「就」），也是边界锚点 */
    private static final Set<String> KNOWN_TERMS = buildKnownTerms();

    /** 贪心挖除已知术语时最多回看几个字 */
    private static final int MAX_TERM_LEN = PHRASE_TERMS.stream()
            .mapToInt(String::length)
            .max()
            .orElse(1);

    /** 首字 → 以该字开头的已知术语 */
    private static final Map<Character, List<String>> HEAD_INDEX = indexTerms(true);

    /** 尾字 → 以该字结尾的已知术语 */
    private static final Map<Character, List<String>> TAIL_INDEX = indexTerms(false);

    /** 单块最多保留几个概念 */
    private static final int MAX_CONCEPTS = 6;

    /** 单个片段生成的最小/最大 n-gram 长度 */
    private static final int MIN_GRAM = 2;
    private static final int MAX_GRAM = 4;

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
        for (String raw : SPLIT.split(text)) {
            // 英文缩写、公式、纯数字先整体剥掉，避免它们和相邻汉字拼成 n-gram
            for (String segment : NON_CHINESE.split(raw)) {
                String s = segment.trim();
                if (s.length() < MIN_GRAM) {
                    continue;
                }
                for (int n = MIN_GRAM; n <= MAX_GRAM; n++) {
                    for (int i = 0; i + n <= s.length(); i++) {
                        String gram = s.substring(i, i + n);
                        if (STOP_WORDS.contains(gram)) {
                            continue;
                        }
                        freq.merge(gram, 1, Integer::sum);
                    }
                }
            }
        }

        // 候选门槛：频次按长度分档，字符只允许汉字，再过停用词与边界对齐
        List<String> ranked = new ArrayList<>(freq.entrySet().stream()
                .filter(e -> e.getValue() >= minFreq(e.getKey().length()))
                .filter(e -> HAN_ONLY.matcher(e.getKey()).matches())
                .filter(e -> !containsStopWord(e.getKey()))
                .filter(e -> alignedWithTerms(e.getKey()))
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

    /**
     * 频次门槛：两字片段最容易切出跨词垃圾，要求 3 次；三字及以上 2 次即可。
     */
    private static int minFreq(int length) {
        return length == MIN_GRAM ? 3 : 2;
    }

    /**
     * 停用词检查。
     *
     * <p>先把片段里的已知术语整体挖掉再查：否则「对象」会被「对」、「就绪」会被「就」误杀，
     * 而它们在术语表里本就是合法概念。
     */
    private static boolean containsStopWord(String gram) {
        String residue = stripKnownTerms(gram);
        for (String stop : STOP_WORDS) {
            if (residue.contains(stop)) {
                return true;
            }
        }
        return false;
    }

    /** 从左到右贪心匹配最长术语，命中处换成占位符，剩下的就是未成词的残片 */
    private static String stripKnownTerms(String gram) {
        StringBuilder out = new StringBuilder(gram.length());
        int i = 0;
        while (i < gram.length()) {
            int limit = Math.min(MAX_TERM_LEN, gram.length() - i);
            int matched = 0;
            for (int len = limit; len >= 1; len--) {
                if (KNOWN_TERMS.contains(gram.substring(i, i + len))) {
                    matched = len;
                    break;
                }
            }
            if (matched == 0) {
                out.append(gram.charAt(i));
                i++;
            } else {
                out.append('·');
                i += matched;
            }
        }
        return out.toString();
    }

    /**
     * 边界对齐：片段必须以某个已知术语开头，并且以某个已知术语结尾。
     *
     * <p>这是去掉跨词碎片的关键。「进程切换」以「进程」开头、以「切换」结尾，放行；
     * 「程切换」的「程」不是任何术语的首字（它是「进程」的尾字），拒绝；
     * 「到就绪」的「到」同样不是任何术语的首字，拒绝。
     */
    private static boolean alignedWithTerms(String gram) {
        List<String> heads = HEAD_INDEX.get(gram.charAt(0));
        if (heads == null || heads.stream().noneMatch(gram::startsWith)) {
            return false;
        }
        List<String> tails = TAIL_INDEX.get(gram.charAt(gram.length() - 1));
        return tails != null && tails.stream().anyMatch(gram::endsWith);
    }

    private static Set<String> buildKnownTerms() {
        Set<String> terms = new HashSet<>(SINGLE_TERMS);
        terms.addAll(PHRASE_TERMS);
        return Set.copyOf(terms);
    }

    private static Map<Character, List<String>> indexTerms(boolean byHead) {
        Map<Character, List<String>> index = new HashMap<>();
        for (String term : KNOWN_TERMS) {
            char key = byHead ? term.charAt(0) : term.charAt(term.length() - 1);
            index.computeIfAbsent(key, k -> new ArrayList<>()).add(term);
        }
        return Map.copyOf(index);
    }

    private static Set<String> buildStopWords() {
        Set<String> words = new HashSet<>();
        // 虚词、助词、介词、连词
        words.addAll(List.of("的", "了", "在", "是", "和", "与", "及", "或", "而", "就",
                "都", "也", "被", "把", "对", "从", "向", "为", "以", "于",
                "之", "其", "且", "则", "并", "地", "得", "着", "过", "们", "这", "那"));
        // 疑问与指代
        words.addAll(List.of("什么", "怎么", "为什么", "这个", "那个", "这些", "那些",
                "我们", "你们", "他们", "它"));
        // 高频但无概念信息
        words.addAll(List.of("可以", "一个", "一种", "一些", "这样", "那样", "如果", "但是",
                "因为", "所以", "然后", "现在", "时候", "问题", "情况", "方法", "方面",
                "就是", "不是", "没有", "已经", "通过", "进行", "以及", "或者", "而且",
                "因此", "如何", "需要", "应该", "可能", "比如", "例如", "其中", "之后",
                "之前", "同时", "还是", "也是", "都是", "这种", "那种", "第一", "第二",
                "第三", "一下", "非常", "比较", "主要", "基本"));
        return Set.copyOf(words);
    }
}
