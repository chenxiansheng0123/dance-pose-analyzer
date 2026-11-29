package com.dancetime.app.report;

import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

import com.dancetime.app.BuildConfig;
import com.dancetime.app.score.DuoAnalysis;

/**
 * DeepSeek API 客户端 —— 把结构化分析数据喂给 LLM，生成私教口吻的报告。
 *
 * 用法：
 *   DeepSeekClient.generate(analysis, new Callback() {
 *       public void onSuccess(DanceReport report) { ... }
 *       public void onFailure(String error) { ... }
 *   });
 *
 * 断网或 API 失败时，callback.onFailure() 会收到错误信息，
 * 调用方可以降级用 FallbackReportGenerator 生成本地模板报告。
 */
public class DeepSeekClient {
    private static final String TAG = "DeepSeekClient";
    private static final String API_URL = "https://api.deepseek.com/chat/completions";
    private static final String MODEL = "deepseek-flash";
    private static final int TIMEOUT_MS = 180000;

    private static final Executor executor = Executors.newSingleThreadExecutor();

    public interface Callback {
        void onSuccess(DanceReport report);
        void onFailure(String error);
    }

    /**
     * 异步生成报告（后台线程调 API，回调在主线程）。
     */
    public static void generate(DuoAnalysis analysis, android.graphics.Bitmap coverImage,
                                 Callback callback) {
        String apiKey = BuildConfig.DEEPSEEK_API_KEY;
        if (apiKey == null || apiKey.trim().isEmpty()) {
            Log.w(TAG, "未配置 API Key，将使用本地模板");
            callback.onFailure("未配置 API Key");
            return;
        }

        Log.d(TAG, "开始调用 DeepSeek API，分数=" + analysis.score 
                + ", 有效帧=" + analysis.validFrames
                + ", 有封面=" + (coverImage != null));
        executor.execute(() -> {
            try {
                String json = callApi(analysis, coverImage, apiKey);
                DanceReport report = DanceReport.fromJson(json);
                Log.i(TAG, "报告生成成功，问题项=" + report.issues.size() 
                        + ", 是否降级=" + report.isFallback);
                runOnMainThread(() -> callback.onSuccess(report));
            } catch (Exception e) {
                Log.e(TAG, "API 调用失败", e);
                runOnMainThread(() -> callback.onFailure(e.getMessage()));
            }
        });
    }

    private static String callApi(DuoAnalysis analysis, android.graphics.Bitmap coverImage,
                                   String apiKey) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("model", MODEL);
        payload.put("max_tokens", 4000);  // 足够容纳 reasoning + content
        payload.put("temperature", 0.7);
        payload.put("response_format", new JSONObject().put("type", "json_object"));

        JSONArray messages = new JSONArray();
        messages.put(new JSONObject()
                .put("role", "system")
                .put("content", buildSystemPrompt()));

        // user message: 文字 + 图片（如果有）
        JSONObject userMsg = new JSONObject().put("role", "user");
        if (coverImage == null) {
            // 无图：纯文本
            userMsg.put("content", buildUserPrompt(analysis));
        } else {
            // 有图：content 数组格式
            JSONArray content = new JSONArray();
            content.put(new JSONObject()
                    .put("type", "text")
                    .put("text", buildUserPrompt(analysis)));
            content.put(new JSONObject()
                    .put("type", "image_url")
                    .put("image_url", new JSONObject()
                            .put("url", bitmapToDataUrl(coverImage))));
            userMsg.put("content", content);
        }
        messages.put(userMsg);

        payload.put("messages", messages);

        HttpURLConnection conn = (HttpURLConnection) new URL(API_URL).openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        conn.setRequestProperty("Authorization", "Bearer " + apiKey);
        conn.setConnectTimeout(TIMEOUT_MS);
        conn.setReadTimeout(TIMEOUT_MS);
        conn.setDoOutput(true);

        try (OutputStream os = conn.getOutputStream()) {
            os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
        }

        int code = conn.getResponseCode();
        if (code != 200) {
            BufferedReader err = new BufferedReader(
                    new InputStreamReader(conn.getErrorStream(), StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = err.readLine()) != null) sb.append(line);
            throw new Exception("HTTP " + code + ": " + sb.toString());
        }

        BufferedReader in = new BufferedReader(
                new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
        StringBuilder response = new StringBuilder();
        String line;
        while ((line = in.readLine()) != null) response.append(line);

        JSONObject resp = new JSONObject(response.toString());
        
        // 记录 token 消耗，便于对照 PC 测试值
        JSONObject usage = resp.optJSONObject("usage");
        if (usage != null) {
            int inTokens = usage.optInt("prompt_tokens", 0);
            int outTokens = usage.optInt("completion_tokens", 0);
            Log.i(TAG, "Token 消耗: 输入=" + inTokens + ", 输出=" + outTokens);
        }
        
        return resp.getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content");
    }

    private static String buildSystemPrompt() {
        return "你是舞蹈私教 Kiri，性格鼓励型、专业又亲切。\n" +
                "你会根据用户的舞蹈表现生成详细的评价报告。\n\n" +
                "语言风格要求：\n" +
                "- 用跳舞的语言，不要技术术语（❌『角度偏差』、✅『没打开身体』）\n" +
                "- 多用生活化比喻（如『像拧紧的毛巾』、『像松了的螺丝』）\n" +
                "- 先肯定优点，再指出问题\n" +
                "- 给出具体可操作的练习建议（不要『多加练习』这种空话）\n" +
                "- 结尾要鼓励性的寄语\n\n" +
                "避免：\n" +
                "- 冰冷的数字和百分比\n" +
                "- 机械的模板化表达\n" +
                "- 过度夸张的词汇";
    }

    private static String buildUserPrompt(DuoAnalysis a) {
        StringBuilder sb = new StringBuilder();
        sb.append("请根据以下舞蹈表现，生成一份评价报告。\n");
        sb.append("（配图是视频中的一帧，你可以观察衣着、姿态、环境等视觉细节。）\n\n");
        
        sb.append("## 整体表现\n");
        sb.append("- 总分：").append(String.format("%.0f", a.score)).append(" 分\n");
        sb.append("- 节奏：").append(qualitativeLag(a.avgLagFrames)).append("\n");
        sb.append("- 五维度：框架 ").append(a.dimensions.framework)
                .append("、核心 ").append(a.dimensions.core)
                .append("、节奏 ").append(a.dimensions.rhythm)
                .append("、力量 ").append(a.dimensions.power)
                .append("、协调 ").append(a.dimensions.coordination).append("\n\n");

        sb.append("## 发现的问题\n");
        
        // 从时间轴和幅度里挑最值得说的问题，转为定性描述
        List<String> issues = pickTopIssues(a);
        for (int i = 0; i < issues.size(); i++) {
            sb.append(i + 1).append(". ").append(issues.get(i)).append("\n");
        }

        sb.append("\n请生成 JSON 格式的报告，严格按以下 schema：\n");
        sb.append("{\n");
        sb.append("  \"summary\": \"2-3 句话的综合评价，先夸优点再说改进方向，要具体不要空话\",\n");
        sb.append("  \"key_points\": [\"3 个核心改进点，每个 6-10 字，用跳舞的语言\"],\n");
        sb.append("  \"issues\": [\n");
        sb.append("    {\n");
        sb.append("      \"title\": \"问题标题（如'核心稳定性有待加强'，不要出现'左膝'这种技术词）\",\n");
        sb.append("      \"time_range\": \"约第 X 秒\"（如果有具体时刻）或留空,\n");
        sb.append("      \"problem\": \"发现的问题：2-3 句话，用生动的比喻描述现象\",\n");
        sb.append("      \"practice\": \"可以这样练：具体可操作的训练方法，包括动作名称、次数、频率\"\n");
        sb.append("    }\n");
        sb.append("  ],\n");
        sb.append("  \"dimensions_comment\": {\n");
        sb.append("    \"framework\": \"1 句话点评框架（动作幅度），用比喻\",\n");
        sb.append("    \"core\": \"1 句话点评核心（身体稳定性），用比喻\",\n");
        sb.append("    \"rhythm\": \"1 句话点评节奏（同步性），用比喻\",\n");
        sb.append("    \"power\": \"1 句话点评力量（发力质量），用比喻\",\n");
        sb.append("    \"coordination\": \"1 句话点评协调（左右对称），用比喻\"\n");
        sb.append("  },\n");
        sb.append("  \"closing\": \"1-2 句鼓励性结尾，像教练对学生说的话\"\n");
        sb.append("}\n\n");
        sb.append("注意：\n");
        sb.append("- issues 数组生成 3-4 个问题即可\n");
        sb.append("- 每个问题的 problem 和 practice 字段要分开，对应『发现的问题』和『可以这样练』\n");
        sb.append("- 不要在描述里出现角度、百分比、偏差值这些数字\n");
        sb.append("- 用跳舞教练会说的话，比如『打开身体』、『收紧核心』、『延展手臂』\n");

        return sb.toString();
    }
    
    /** 把帧数滞后转为定性描述 */
    private static String qualitativeLag(float lagFrames) {
        float lagSec = Math.abs(lagFrames) / 30f;
        if (lagSec < 0.1f) return "节奏几乎同步，像影子一样紧跟老师";
        if (lagSec < 0.3f) return "节奏稍微慢了一点点，不过问题不大";
        if (lagSec < 0.5f) return "节奏有点拖，动作总是慢半拍";
        return "节奏明显跟不上，像是隔了一层反应时间";
    }
    
    /** 把幅度比值转为定性描述 */
    private static String qualitativeAmplitude(float ratio) {
        if (ratio > 1.5f) return "动作幅度太大了，有点'放飞自我'";
        if (ratio > 1.2f) return "动作幅度稍大，收一收会更稳";
        if (ratio > 0.8f) return "幅度控制得刚刚好";
        if (ratio > 0.6f) return "动作幅度偏小，不够舒展";
        return "幅度严重不足，像是没打开身体";
    }
    
    /** 把角度偏差转为定性描述 */
    private static String qualitativeDiff(float diffDeg) {
        if (diffDeg > 50f) return "偏差很大";
        if (diffDeg > 30f) return "偏差明显";
        if (diffDeg > 15f) return "有点偏";
        return "基本一致";
    }
    
    /** 从时间轴和幅度数据里挑出最值得说的几个问题，转为定性描述 */
    private static List<String> pickTopIssues(DuoAnalysis a) {
        List<String> issues = new ArrayList<>();
        
        // 时间轴里挑最差的 3 个时刻
        int timelineCount = 0;
        for (DuoAnalysis.TimelineIssue t : a.timeline) {
            if (timelineCount++ >= 3 || t.joints.isEmpty()) break;
            DuoAnalysis.JointIssue worst = t.joints.get(0);
            String part = DuoAnalysis.jointCn(worst.joint);
            String qual = qualitativeDiff(worst.diffDeg);
            issues.add(String.format("%s（约第 %.1f 秒）：%s", part, t.timeSec, qual));
        }
        
        // 幅度对比里挑异常的（>1.5 或 <0.6）
        for (Map.Entry<String, DuoAnalysis.AmplitudeCompare> e : a.amplitude.entrySet()) {
            if (issues.size() >= 5) break;
            float ratio = e.getValue().ratio;
            if (ratio > 1.5f || ratio < 0.6f) {
                String part = DuoAnalysis.jointCn(e.getKey());
                issues.add(part + "：" + qualitativeAmplitude(ratio));
            }
        }
        
        return issues;
    }

    /** 
     * Bitmap → data URL (data:image/jpeg;base64,...)
     * 用 JPEG 85 质量压缩，短边 480px 的图约 50-100KB。
     */
    private static String bitmapToDataUrl(android.graphics.Bitmap bmp) {
        java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
        bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, baos);
        byte[] bytes = baos.toByteArray();
        String base64 = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP);
        return "data:image/jpeg;base64," + base64;
    }

    private static void runOnMainThread(Runnable r) {
        android.os.Handler mainHandler = new android.os.Handler(
                android.os.Looper.getMainLooper());
        mainHandler.post(r);
    }
}
