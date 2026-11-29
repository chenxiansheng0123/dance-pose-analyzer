package com.dancetime.app.score;

import com.dancetime.app.pose.DuoFrame;
import com.dancetime.app.pose.JointAngle;
import com.dancetime.app.pose.PoseFrame;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 评分引擎，支持两种模式：
 * 1. 单人跨视频对比（原有）：用户视频 vs 标准动作视频，DTW 时序对齐
 * 2. 双人同视频对比（新增）：同一视频里的老师 vs 学生，含镜像 + 滞后补偿
 */
public class DanceScorer {

    private static final float TOLERANCE_DEG = 45f;

    private static final Map<String, Float> WEIGHTS = new HashMap<String, Float>() {{
        put("left_elbow",    2.0f); put("right_elbow",   2.0f);
        put("left_shoulder", 1.5f); put("right_shoulder",1.5f);
        put("left_knee",     1.2f); put("right_knee",    1.2f);
        put("left_hip",      1.0f); put("right_hip",     1.0f);
    }};

    private static final String[][] MIRROR_PAIRS = {
        {"left_elbow",    "right_elbow"},
        {"left_shoulder", "right_shoulder"},
        {"left_knee",     "right_knee"},
        {"left_hip",      "right_hip"},
    };

    // 滞后搜索窗口：±3 帧 = ±1.5 秒（采样 0.5s/帧）
    private static final int LAG_WINDOW = 3;

    // ── 详细分析（报告用） ────────────────────────────────────

    /** 时间轴只保留分数低于这个阈值的帧作为"问题时刻"。 */
    private static final float ISSUE_SCORE_THRESHOLD = 70f;
    /** 时间轴最多输出几个问题时刻。 */
    private static final int MAX_TIMELINE_ITEMS = 8;
    /** 每个问题时刻最多列几个关节。 */
    private static final int MAX_JOINTS_PER_ITEM = 3;
    /** 采样间隔（毫秒），和 PoseExtractor 保持一致。 */
    private static final float SAMPLE_SEC = 0.5f;

    /**
     * 详细分析，产出报告所需的全部结构化数据。
     *
     * 在 scoreDuo() 的基础上额外算：
     *   - 时间轴问题定位：哪几秒分数最低、是哪些关节出的问题
     *   - 幅度对比：师生各关节活动范围的比值（"你的手臂只展开到老师的 59%"）
     *   - 五维度评分：框架/核心/节奏/力量/协调
     */
    public static DuoAnalysis analyzeDuo(List<DuoFrame> duoFrames) {
        if (duoFrames == null || duoFrames.isEmpty())
            return DuoAnalysis.failed("没有可分析的帧");

        List<Map<String, Float>> tSeq = new ArrayList<>();
        List<Map<String, Float>> sSeq = new ArrayList<>();
        for (DuoFrame f : duoFrames) {
            tSeq.add(toMap(f.teacherJoints));
            sSeq.add(toMap(f.studentJoints));
        }

        boolean useMirror = estimateScore(tSeq, sSeq, true, 10)
                          > estimateScore(tSeq, sSeq, false, 10);

        int n = Math.min(tSeq.size(), sSeq.size());
        List<Float> frameScores = new ArrayList<>();
        List<Integer> lags = new ArrayList<>();
        Map<String, List<Float>> errAcc = new HashMap<>();
        List<DuoAnalysis.TimelineIssue> allFrames = new ArrayList<>();

        for (int i = 0; i < n; i++) {
            Map<String, Float> ta = tSeq.get(i);
            if (ta.isEmpty()) continue;

            float bestScore = -1f;
            int bestLag = 0;
            Map<String, Float> bestErrors = new HashMap<>();

            for (int d = -LAG_WINDOW; d <= LAG_WINDOW; d++) {
                int j = i + d;
                if (j < 0 || j >= n) continue;
                Map<String, Float> sa = sSeq.get(j);
                if (sa.isEmpty()) continue;
                if (useMirror) sa = mirrorAngles(sa);
                Map<String, Float> errs = new HashMap<>();
                float sc = scorePairWithErrors(ta, sa, errs);
                if (sc < 0) continue;
                if (sc > bestScore) { bestScore = sc; bestLag = d; bestErrors = errs; }
            }
            if (bestScore < 0) continue;

            frameScores.add(bestScore);
            lags.add(bestLag);
            for (Map.Entry<String, Float> e : bestErrors.entrySet())
                errAcc.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).add(e.getValue());

            // 该帧偏差最大的几个关节
            List<Map.Entry<String, Float>> sorted = new ArrayList<>(bestErrors.entrySet());
            sorted.sort((a, b) -> Float.compare(b.getValue(), a.getValue()));
            List<DuoAnalysis.JointIssue> jointIssues = new ArrayList<>();
            for (int k = 0; k < Math.min(MAX_JOINTS_PER_ITEM, sorted.size()); k++) {
                jointIssues.add(new DuoAnalysis.JointIssue(
                        sorted.get(k).getKey(), sorted.get(k).getValue()));
            }
            allFrames.add(new DuoAnalysis.TimelineIssue(
                    i * SAMPLE_SEC, i, bestScore, jointIssues));
        }

        if (frameScores.isEmpty()) return DuoAnalysis.failed("没有有效的对比帧");

        float sumScore = 0f;
        for (float s : frameScores) sumScore += s;
        float overall = sumScore / frameScores.size();

        float sumLag = 0f;
        for (int l : lags) sumLag += l;
        float avgLag = sumLag / lags.size();

        Map<String, Float> avgErrors = new LinkedHashMap<>();
        for (Map.Entry<String, List<Float>> e : errAcc.entrySet()) {
            float es = 0f;
            for (float v : e.getValue()) es += v;
            avgErrors.put(e.getKey(), es / e.getValue().size());
        }

        // 时间轴：挑出分数低的帧，按分数升序，取前 N 个
        List<DuoAnalysis.TimelineIssue> timeline = new ArrayList<>();
        for (DuoAnalysis.TimelineIssue t : allFrames)
            if (t.score < ISSUE_SCORE_THRESHOLD) timeline.add(t);
        timeline.sort((a, b) -> Float.compare(a.score, b.score));
        if (timeline.size() > MAX_TIMELINE_ITEMS)
            timeline = new ArrayList<>(timeline.subList(0, MAX_TIMELINE_ITEMS));

        Map<String, DuoAnalysis.AmplitudeCompare> amplitude = calcAmplitude(tSeq, sSeq);
        DuoAnalysis.Dimensions dims = calcDimensions(amplitude, avgLag, overall);

        int tValid = 0, sValid = 0;
        for (Map<String, Float> m : tSeq) if (!m.isEmpty()) tValid++;
        for (Map<String, Float> m : sSeq) if (!m.isEmpty()) sValid++;

        return new DuoAnalysis(overall, frameScores.size(),
                n > 0 ? (float) tValid / n : 0f,
                n > 0 ? (float) sValid / n : 0f,
                avgLag, useMirror, avgErrors, timeline, amplitude, dims, null);
    }

    /** 各关节活动范围（max-min）的师生对比。 */
    private static Map<String, DuoAnalysis.AmplitudeCompare> calcAmplitude(
            List<Map<String, Float>> tSeq, List<Map<String, Float>> sSeq) {
        Map<String, DuoAnalysis.AmplitudeCompare> out = new LinkedHashMap<>();
        for (String joint : WEIGHTS.keySet()) {
            float tMin = Float.MAX_VALUE, tMax = -Float.MAX_VALUE;
            float sMin = Float.MAX_VALUE, sMax = -Float.MAX_VALUE;
            int tCount = 0, sCount = 0;
            for (Map<String, Float> m : tSeq) {
                Float v = m.get(joint);
                if (v == null) continue;
                tMin = Math.min(tMin, v); tMax = Math.max(tMax, v); tCount++;
            }
            for (Map<String, Float> m : sSeq) {
                Float v = m.get(joint);
                if (v == null) continue;
                sMin = Math.min(sMin, v); sMax = Math.max(sMax, v); sCount++;
            }
            // 样本太少算出来的范围不可信
            if (tCount < 5 || sCount < 5) continue;

            float tRange = tMax - tMin, sRange = sMax - sMin;
            // 老师本身几乎没动的关节，比值没有意义，直接记 1.0
            float ratio = tRange > 10f ? sRange / tRange : 1.0f;
            out.put(joint, new DuoAnalysis.AmplitudeCompare(tRange, sRange, ratio));
        }
        return out;
    }

    /**
     * 五维度评分。
     *
     * 说明哪些是实测、哪些是近似，避免误读：
     *   framework    实测：幅度比值偏离 1 的程度
     *   rhythm       实测：滞后帧数
     *   coordination 实测：左右同名关节的幅度比值差异
     *   power        近似：用学生的活动范围当作发力强度的代理指标
     *   core         近似：由总分推导，没有单独测髋部稳定性
     */
    private static DuoAnalysis.Dimensions calcDimensions(
            Map<String, DuoAnalysis.AmplitudeCompare> amp,
            float avgLag, float overallScore) {

        // 框架：比值越接近 1 越好
        float fwSum = 0f; int fwCount = 0;
        for (DuoAnalysis.AmplitudeCompare a : amp.values()) {
            fwSum += 100f * (1f - Math.min(1f, Math.abs(1f - a.ratio)));
            fwCount++;
        }
        int framework = fwCount > 0 ? Math.round(fwSum / fwCount) : 70;

        // 节奏：滞后越小越好。±1 帧 = 0.5 秒，扣 20 分
        int rhythm = Math.max(50, Math.round(100f - Math.abs(avgLag) * 20f));

        // 力量：用学生活动范围做代理，60° 视为满幅
        float pwSum = 0f; int pwCount = 0;
        for (DuoAnalysis.AmplitudeCompare a : amp.values()) {
            pwSum += Math.min(100f, a.studentRange / 60f * 100f);
            pwCount++;
        }
        int power = pwCount > 0 ? Math.round(pwSum / pwCount) : 65;

        // 协调：左右同名关节的幅度比值应该接近
        String[] bases = {"elbow", "shoulder", "knee", "hip"};
        float coSum = 0f; int coCount = 0;
        for (String base : bases) {
            DuoAnalysis.AmplitudeCompare l = amp.get("left_" + base);
            DuoAnalysis.AmplitudeCompare r = amp.get("right_" + base);
            if (l == null || r == null) continue;
            coSum += Math.abs(l.ratio - r.ratio);
            coCount++;
        }
        int coordination = coCount > 0
                ? Math.round(100f - Math.min(100f, coSum / coCount * 100f)) : 70;

        int core = Math.round(Math.min(100f, overallScore * 1.05f));

        return new DuoAnalysis.Dimensions(
                clamp(framework), clamp(core), clamp(rhythm),
                clamp(power), clamp(coordination));
    }

    private static int clamp(int v) { return Math.max(0, Math.min(100, v)); }

    // ── 双人同视频评分 ────────────────────────────────────────

    public static DuoScoreResult scoreDuo(List<DuoFrame> duoFrames) {
        List<Map<String, Float>> tSeq = new ArrayList<>();
        List<Map<String, Float>> sSeq = new ArrayList<>();
        for (DuoFrame f : duoFrames) {
            tSeq.add(toMap(f.teacherJoints));
            sSeq.add(toMap(f.studentJoints));
        }
        float normalScore = estimateScore(tSeq, sSeq, false, 10);
        float mirrorScore = estimateScore(tSeq, sSeq, true,  10);
        boolean useMirror = mirrorScore > normalScore;
        return scoreDuoFull(tSeq, sSeq, useMirror);
    }

    private static float estimateScore(List<Map<String, Float>> tSeq,
                                        List<Map<String, Float>> sSeq,
                                        boolean mirror, int sampleCount) {
        int n = Math.min(Math.min(tSeq.size(), sSeq.size()), sampleCount);
        float sum = 0f; int cnt = 0;
        for (int i = 0; i < n; i++) {
            float s = scorePair(tSeq.get(i),
                    mirror ? mirrorAngles(sSeq.get(i)) : sSeq.get(i));
            if (s > 0) { sum += s; cnt++; }
        }
        return cnt > 0 ? sum / cnt : 0f;
    }

    private static DuoScoreResult scoreDuoFull(List<Map<String, Float>> tSeq,
                                                 List<Map<String, Float>> sSeq,
                                                 boolean useMirror) {
        int n = Math.min(tSeq.size(), sSeq.size());
        List<Float> frameScores = new ArrayList<>();
        List<Integer> lags = new ArrayList<>();
        Map<String, List<Float>> errAcc = new HashMap<>();

        for (int i = 0; i < n; i++) {
            Map<String, Float> ta = tSeq.get(i);
            if (ta.isEmpty()) continue;

            float bestScore = -1f;
            int bestLag = 0;
            Map<String, Float> bestErrors = new HashMap<>();

            for (int d = -LAG_WINDOW; d <= LAG_WINDOW; d++) {
                int j = i + d;
                if (j < 0 || j >= n) continue;
                Map<String, Float> sa = sSeq.get(j);
                if (sa.isEmpty()) continue;
                if (useMirror) sa = mirrorAngles(sa);
                Map<String, Float> errs = new HashMap<>();
                float sc = scorePairWithErrors(ta, sa, errs);
                if (sc < 0) continue;
                if (sc > bestScore) { bestScore = sc; bestLag = d; bestErrors = errs; }
            }

            if (bestScore < 0) continue;
            frameScores.add(bestScore);
            lags.add(bestLag);
            for (Map.Entry<String, Float> e : bestErrors.entrySet())
                errAcc.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).add(e.getValue());
        }

        if (frameScores.isEmpty()) return DuoScoreResult.failed("没有有效的对比帧");

        float sumScore = 0f;
        for (float s : frameScores) sumScore += s;
        float overall = sumScore / frameScores.size();

        Map<String, Float> avgErrors = new HashMap<>();
        for (Map.Entry<String, List<Float>> e : errAcc.entrySet()) {
            float es = 0f;
            for (float v : e.getValue()) es += v;
            avgErrors.put(e.getKey(), es / e.getValue().size());
        }

        float sumLag = 0f;
        for (int l : lags) sumLag += l;
        float avgLag = lags.isEmpty() ? 0f : sumLag / lags.size();

        return new DuoScoreResult(overall, avgErrors, avgLag,
                frameScores.size(), useMirror, null);
    }

    private static Map<String, Float> mirrorAngles(Map<String, Float> angles) {
        Map<String, Float> out = new HashMap<>(angles);
        for (String[] pair : MIRROR_PAIRS) {
            String l = pair[0], r = pair[1];
            Float lv = angles.get(l), rv = angles.get(r);
            if (lv != null) out.put(r, lv); else out.remove(r);
            if (rv != null) out.put(l, rv); else out.remove(l);
        }
        return out;
    }

    private static float scorePair(Map<String, Float> ta, Map<String, Float> sa) {
        return scorePairWithErrors(ta, sa, null);
    }

    private static float scorePairWithErrors(Map<String, Float> ta, Map<String, Float> sa,
                                              Map<String, Float> errOut) {
        Map<String, Float> scores = new HashMap<>();
        float wSum = 0f, wTot = 0f;
        for (Map.Entry<String, Float> e : WEIGHTS.entrySet()) {
            String name = e.getKey();
            Float tv = ta.get(name), sv = sa.get(name);
            if (tv == null || sv == null) continue;
            float diff = Math.abs(tv - sv);
            float js = Math.max(0f, 100f * (1f - diff / TOLERANCE_DEG));
            if (errOut != null) errOut.put(name, diff);
            scores.put(name, js);
            wSum += js * e.getValue(); wTot += e.getValue();
        }
        if (wTot == 0f) return -1f;
        float avg = wSum / wTot;
        float worst = Float.MAX_VALUE;
        for (float s : scores.values()) worst = Math.min(worst, s);
        if (worst == Float.MAX_VALUE) worst = avg;
        return worst < 60f ? avg * (0.6f + 0.4f * worst / 60f) : avg;
    }

    // ── 单人跨视频对比（原有，向后兼容） ─────────────────────

    public static FrameScore scoreFrame(PoseFrame user, PoseFrame standard) {
        Map<String, Float> userMap = toMap(user.joints);
        Map<String, Float> stdMap  = toMap(standard.joints);
        Map<String, Float> errors = new HashMap<>();
        Map<String, Float> scores = new HashMap<>();
        float weightedSum = 0f, weightTotal = 0f;
        for (String name : WEIGHTS.keySet()) {
            Float ua = userMap.get(name), sa = stdMap.get(name);
            if (ua == null || sa == null) continue;
            float diff = Math.abs(ua - sa);
            float js   = Math.max(0f, 100f * (1f - diff / TOLERANCE_DEG));
            errors.put(name, diff); scores.put(name, js);
            weightedSum += js * WEIGHTS.get(name);
            weightTotal += WEIGHTS.get(name);
        }
        if (weightTotal == 0f) return new FrameScore(0f, errors, scores);
        float avg = weightedSum / weightTotal;
        float worst = Float.MAX_VALUE;
        for (float s : scores.values()) worst = Math.min(worst, s);
        if (worst == Float.MAX_VALUE) worst = avg;
        float finalScore = worst < 60f ? avg * (0.6f + 0.4f * worst / 60f) : avg;
        return new FrameScore(finalScore, errors, scores);
    }

    public static List<int[]> dtwAlign(List<PoseFrame> us, List<PoseFrame> ss,
                                        float windowRatio) {
        int n = us.size(), m = ss.size();
        if (n == 0 || m == 0) return new ArrayList<>();
        int window = Math.max(1, (int)(Math.max(n, m) * windowRatio));
        double slope = (double) m / n;
        double INF = Double.MAX_VALUE / 2;
        double[][] cost = new double[n + 1][m + 1];
        for (double[] row : cost) Arrays.fill(row, INF);
        cost[0][0] = 0;
        for (int i = 1; i <= n; i++) {
            int j0 = Math.max(1, (int)(i * slope - window));
            int j1 = Math.min(m, (int)(i * slope + window) + 1);
            for (int j = j0; j <= j1; j++) {
                double d = frameDist(us.get(i-1), ss.get(j-1));
                double prev = Math.min(cost[i-1][j], Math.min(cost[i][j-1], cost[i-1][j-1]));
                cost[i][j] = d + prev;
            }
        }
        if (cost[n][m] >= INF) return new ArrayList<>();
        List<int[]> path = new ArrayList<>();
        int i = n, j = m;
        while (i > 0 && j > 0) {
            path.add(new int[]{i - 1, j - 1});
            double c00 = cost[i-1][j-1], c10 = cost[i-1][j], c01 = cost[i][j-1];
            if (c00 <= c10 && c00 <= c01) { i--; j--; }
            else if (c10 <= c01)           { i--; }
            else                            { j--; }
        }
        java.util.Collections.reverse(path);
        return path;
    }

    private static double frameDist(PoseFrame a, PoseFrame b) {
        Map<String, Float> ma = toMap(a.joints), mb = toMap(b.joints);
        double sum = 0; int cnt = 0;
        for (String name : WEIGHTS.keySet()) {
            Float va = ma.get(name), vb = mb.get(name);
            if (va == null || vb == null) continue;
            double d = (va - vb) / TOLERANCE_DEG;
            sum += d * d; cnt++;
        }
        return cnt == 0 ? 1.0 : Math.sqrt(sum / cnt);
    }

    public static ScoreResult score(List<PoseFrame> userFrames, List<PoseFrame> stdFrames) {
        List<int[]> path = dtwAlign(userFrames, stdFrames, 0.3f);
        if (path.isEmpty()) return ScoreResult.failed("时序对齐失败");
        Map<String, List<Float>> errorsByJoint = new HashMap<>();
        List<Float> frameScores = new ArrayList<>();
        for (int[] pair : path) {
            FrameScore fs = scoreFrame(userFrames.get(pair[0]), stdFrames.get(pair[1]));
            frameScores.add(fs.score);
            for (Map.Entry<String, Float> e : fs.jointErrors.entrySet())
                errorsByJoint.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).add(e.getValue());
        }
        float sumScore = 0f; int valid = 0;
        for (float s : frameScores) { if (s > 0) { sumScore += s; valid++; } }
        float finalScore = valid > 0 ? sumScore / valid : 0f;
        Map<String, Float> avgErrors = new HashMap<>();
        for (Map.Entry<String, List<Float>> e : errorsByJoint.entrySet()) {
            float es = 0f;
            for (float v : e.getValue()) es += v;
            avgErrors.put(e.getKey(), es / e.getValue().size());
        }
        return new ScoreResult(finalScore, avgErrors, path.size(), null);
    }

    static Map<String, Float> toMap(List<JointAngle> joints) {
        Map<String, Float> m = new HashMap<>();
        for (JointAngle j : joints) m.put(j.name, j.angleDeg);
        return m;
    }
}
