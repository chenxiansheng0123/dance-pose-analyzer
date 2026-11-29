package com.dancetime.app.report;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 分析报告数据模型，对应 LLM 返回的 JSON。
 */
public class DanceReport {

    /** 一个具体问题（对应报告里"这次先关注"下面的每一条）。 */
    public static class Issue {
        public final String title;        // 问题标题，如"核心稳定性有待加强"
        public final String timeRange;    // 相关片段，如"约第 1-5 秒"
        public final String problem;      // 发现的问题（生活化描述）
        public final String practice;     // 可以这样练（具体训练方法）

        public Issue(String title, String timeRange,
                     String problem, String practice) {
            this.title = title;
            this.timeRange = timeRange;
            this.problem = problem;
            this.practice = practice;
        }
    }

    public final String summary;                       // 综合评价
    public final List<String> keyPoints;               // 核心改进点
    public final List<Issue> issues;                   // 问题列表
    public final Map<String, String> dimensionComments;// 维度 → 点评
    public final String closing;                       // 结尾寄语
    public final boolean isFallback;                   // 是否本地降级生成

    public DanceReport(String summary, List<String> keyPoints, List<Issue> issues,
                       Map<String, String> dimensionComments, String closing,
                       boolean isFallback) {
        this.summary = summary != null ? summary : "";
        this.keyPoints = keyPoints != null ? keyPoints : new ArrayList<>();
        this.issues = issues != null ? issues : new ArrayList<>();
        this.dimensionComments = dimensionComments != null
                ? dimensionComments : new LinkedHashMap<>();
        this.closing = closing != null ? closing : "";
        this.isFallback = isFallback;
    }

    /**
     * 解析 LLM 返回的 JSON。
     *
     * 对缺字段、类型不符都做了容错——LLM 偶尔会少给字段或把数组写成字符串，
     * 这种情况下用空值兜底，不让整个报告解析失败。
     */
    public static DanceReport fromJson(String json) throws JSONException {
        JSONObject root = new JSONObject(json);

        String summary = root.optString("summary", "");
        String closing = root.optString("closing", "");

        List<String> keyPoints = new ArrayList<>();
        JSONArray kpArray = root.optJSONArray("key_points");
        if (kpArray != null) {
            for (int i = 0; i < kpArray.length(); i++) {
                String kp = kpArray.optString(i, null);
                if (kp != null && !kp.isEmpty()) keyPoints.add(kp);
            }
        }

        List<Issue> issues = new ArrayList<>();
        JSONArray issArray = root.optJSONArray("issues");
        if (issArray != null) {
            for (int i = 0; i < issArray.length(); i++) {
                JSONObject o = issArray.optJSONObject(i);
                if (o == null) continue;
                // problem/practice 是新字段名；description/suggestion 是旧名，
                // 保留兼容读取，避免模型偶尔按旧 schema 返回时整条卡片变空
                String problem = o.optString("problem", "");
                if (problem.isEmpty()) problem = o.optString("description", "");
                String practice = o.optString("practice", "");
                if (practice.isEmpty()) practice = o.optString("suggestion", "");

                issues.add(new Issue(
                        o.optString("title", "未命名问题"),
                        o.optString("time_range", ""),
                        problem,
                        practice));
            }
        }

        Map<String, String> dims = new LinkedHashMap<>();
        JSONObject dimObj = root.optJSONObject("dimensions_comment");
        if (dimObj != null) {
            for (String key : new String[]{"framework", "core", "rhythm",
                                            "power", "coordination"}) {
                String v = dimObj.optString(key, "");
                if (!v.isEmpty()) dims.put(key, v);
            }
        }

        return new DanceReport(summary, keyPoints, issues, dims, closing, false);
    }

    /** 维度英文 key → 中文名。 */
    public static String dimensionCn(String key) {
        switch (key) {
            case "framework":    return "框架";
            case "core":         return "核心";
            case "rhythm":       return "节奏";
            case "power":        return "力量";
            case "coordination": return "协调";
            default:             return key;
        }
    }
}
