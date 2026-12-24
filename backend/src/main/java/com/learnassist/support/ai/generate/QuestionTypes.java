package com.learnassist.support.ai.generate;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 题型常量与规整/判分辅助。
 *
 * <p>题型：
 * <ul>
 *   <li>客观题：SINGLE 单选、MULTI 多选、JUDGE 判断、FILL 填空（确定答案，程序判分）；</li>
 *   <li>主观题：SHORT 简答、ESSAY 论述、ALGO 算法（参考答案 + 评分要点，提交后由 AI 按要点评分）。</li>
 * </ul>
 * 题库/复习与出卷均支持全部 7 种题型。
 */
public final class QuestionTypes {

    public static final String SINGLE = "SINGLE";
    public static final String MULTI = "MULTI";
    public static final String JUDGE = "JUDGE";
    public static final String FILL = "FILL";
    public static final String SHORT = "SHORT";
    public static final String ESSAY = "ESSAY";
    public static final String ALGO = "ALGO";

    /** 主观题：简答 / 论述 / 算法，提交后 AI 按参考答案与要点评分 */
    public static final List<String> SUBJECTIVE_TYPES = List.of(SHORT, ESSAY, ALGO);
    /** 题库/复习/换一题支持的题型（客观 4 种 + 主观 3 种） */
    public static final List<String> BANK_TYPES = List.of(SINGLE, MULTI, JUDGE, FILL, SHORT, ESSAY, ALGO);
    /** 出卷支持的全部题型 */
    public static final List<String> PAPER_TYPES = BANK_TYPES;

    private QuestionTypes() {
    }

    /** 归一化题型名；不认识返回 null（中英文别名都接受） */
    public static String normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String s = raw.trim().toUpperCase();
        return switch (s) {
            case "SINGLE", "SINGLE_CHOICE", "单选", "单选题" -> SINGLE;
            case "MULTI", "MULTIPLE", "MULTI_CHOICE", "多选", "多选题", "不定项", "不定项选择题" -> MULTI;
            case "JUDGE", "TRUE_FALSE", "判断", "判断题" -> JUDGE;
            case "FILL", "BLANK", "填空", "填空题" -> FILL;
            case "SHORT", "简答", "简答题", "问答", "问答题" -> SHORT;
            case "ESSAY", "论述", "论述题", "分析论述题" -> ESSAY;
            case "ALGO", "ALGORITHM", "算法", "算法题", "算法设计", "算法设计题", "编程题", "程序设计题", "代码题" -> ALGO;
            default -> null;
        };
    }

    /** 是否主观题（简答/论述/算法） */
    public static boolean isSubjective(String type) {
        String t = normalize(type);
        return t != null && SUBJECTIVE_TYPES.contains(t);
    }

    /** 题库/队列里显示的短标签 */
    public static String shortLabel(String type) {
        String t = normalize(type);
        if (t == null) {
            return "单选";
        }
        return switch (t) {
            case MULTI -> "多选";
            case JUDGE -> "判断";
            case FILL -> "填空";
            case SHORT -> "简答";
            case ESSAY -> "论述";
            case ALGO -> "算法";
            default -> "单选";
        };
    }

    /** 试卷分节标题 */
    public static String sectionTitle(String type) {
        String t = normalize(type);
        if (t == null) {
            return "单项选择题";
        }
        return switch (t) {
            case MULTI -> "多项选择题";
            case JUDGE -> "判断题";
            case FILL -> "填空题";
            case SHORT -> "简答题";
            case ESSAY -> "论述题";
            case ALGO -> "算法题";
            default -> "单项选择题";
        };
    }

    public static int defaultScore(String type) {
        String t = normalize(type);
        if (t == null) {
            return 2;
        }
        return switch (t) {
            case MULTI -> 4;
            case JUDGE -> 1;
            case FILL -> 2;
            case SHORT -> 10;
            case ESSAY, ALGO -> 15;
            default -> 2;
        };
    }

    /** 从 "A、B、D" / "abd" / "答案：ABD" 这类写法里提取选项字母并升序去重 */
    public static String normalizeKeys(String raw) {
        if (raw == null) {
            return "";
        }
        Set<Character> set = new LinkedHashSet<>();
        String up = raw.toUpperCase();
        for (int i = 0; i < up.length(); i++) {
            char c = up.charAt(i);
            if (c >= 'A' && c <= 'Z') {
                set.add(c);
            }
        }
        List<Character> list = new ArrayList<>(set);
        list.sort(Character::compareTo);
        StringBuilder sb = new StringBuilder();
        for (Character c : list) {
            sb.append(c);
        }
        return sb.toString();
    }

    /** 判断题答案归一化成 A=对 / B=错；无法判断返回 null */
    public static String normalizeJudge(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim().toLowerCase().replace(" ", "");
        if (s.isEmpty()) {
            return null;
        }
        if (s.contains("不正确") || s.contains("错误") || s.contains("错") || s.equals("false")
                || s.equals("f") || s.equals("×") || s.equals("x") || s.equals("✗")
                || s.equals("b") || s.equals("no")) {
            return "B";
        }
        if (s.contains("正确") || s.contains("对") || s.equals("true") || s.equals("t")
                || s.equals("√") || s.equals("✓") || s.equals("a") || s.equals("yes")) {
            return "A";
        }
        return null;
    }

    /** 选项字母下标（A=0,B=1...） */
    public static int letterIndex(char c) {
        return c >= 'A' && c <= 'Z' ? c - 'A' : -1;
    }

    /** 文本比较用：去首尾空白、全角空格、合并空白、转小写 */
    public static String normalizeText(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace('　', ' ').trim().toLowerCase().replaceAll("\s+", "");
    }

    /** 填空题参考答案的可接受写法（| 或 ｜ 分隔） */
    public static List<String> fillAlternatives(String reference) {
        if (reference == null || reference.isBlank()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String part : reference.split("[|｜]")) {
            String t = part.trim();
            if (!t.isEmpty()) {
                out.add(t);
            }
        }
        return out;
    }

    /** 填空题判分：用户输入与任一可接受写法归一化后相等即对 */
    public static boolean gradeFill(String userAnswer, String reference) {
        String user = normalizeText(userAnswer);
        if (user.isEmpty()) {
            return false;
        }
        for (String alt : fillAlternatives(reference)) {
            if (normalizeText(alt).equals(user)) {
                return true;
            }
        }
        return false;
    }
}
