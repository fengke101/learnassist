package com.learnassist.support.ai.generate;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 题型常量与规整/判分辅助。
 *
 * <p>题库/复习以客观题为主：SINGLE 单选、MULTI 多选、JUDGE 判断、FILL 填空；
 * 出卷额外支持 SHORT 简答（给参考答案，不自动判分）。
 */
public final class QuestionTypes {

    public static final String SINGLE = "SINGLE";
    public static final String MULTI = "MULTI";
    public static final String JUDGE = "JUDGE";
    public static final String FILL = "FILL";
    public static final String SHORT = "SHORT";

    /** 题库/复习/换一题支持的客观题型 */
    public static final List<String> BANK_TYPES = List.of(SINGLE, MULTI, JUDGE, FILL);
    /** 出卷支持的全部题型 */
    public static final List<String> PAPER_TYPES = List.of(SINGLE, MULTI, JUDGE, FILL, SHORT);

    private QuestionTypes() {
    }

    /** 归一化题型名；不认识返回 null（单选/多选题等中文别名也接受） */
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
            case "SHORT", "ESSAY", "简答", "简答题", "问答", "问答题" -> SHORT;
            default -> null;
        };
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
        return raw.replace('\u3000', ' ').trim().toLowerCase().replaceAll("\\s+", "");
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
