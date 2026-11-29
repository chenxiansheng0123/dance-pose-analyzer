package com.dancetime.app.score;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 详细分析结果：报告生成所需的全部结构化数据。
 *
 * 和 DuoScoreResult 的区别：
 *   DuoScoreResult 只有总分和各关节平均误差，够显示一个分数；
 *   DuoAnalysis 还包含时间轴问题定位、幅度对比、五维度评分，
 *   这些是生成"第 N 秒哪个关节怎么了、该怎么练"这类报告的原料。
 */
public class DuoAnalysis {

    /** 单个时刻的问题。 */
    public static class TimelineIssue {
        public final float timeSec;        // 该帧对应的秒数
        public final int frameIdx;         // 帧序号
        public final float score;          // 该帧得分
        public final List<JointIssue> joints;  // 问题最大的几个关节

        public TimelineIssue(float timeSec, int frameIdx, float score,
                             List<JointIssue> joints) {
            this.timeSec = timeSec;
            this.frameIdx = frameIdx;
            this.score = score;
            this.joints = joints;
        }
    }

    /** 某个关节在某一时刻的偏差。 */
    public static class JointIssue {
        public final String joint;   // 关节名（英文 key）
        public final float diffDeg;  // 角度偏差

        public JointIssue(String joint, float diffDeg) {
            this.joint = joint;
            this.diffDeg = diffDeg;
        }
    }

    /** 某个关节的活动范围对比。 */
    public static class AmplitudeCompare {
        public final float teacherRange;  // 老师的活动范围（度）
        public final float studentRange;  // 学生的活动范围（度）
        public final float ratio;         // 学生/老师，1.0 表示一致

        public AmplitudeCompare(float teacherRange, float studentRange, float ratio) {
            this.teacherRange = teacherRange;
            this.studentRange = studentRange;
            this.ratio = ratio;
        }
    }

    /** 五维度评分，每项 0-100。 */
    public static class Dimensions {
        public final int framework;     // 框架：动作幅度是否到位
        public final int core;          // 核心：身体中段稳定性
        public final int rhythm;        // 节奏：与老师的同步性
        public final int power;         // 力量：发力质量
        public final int coordination;  // 协调：左右对称性

        public Dimensions(int framework, int core, int rhythm,
                          int power, int coordination) {
            this.framework = framework;
            this.core = core;
            this.rhythm = rhythm;
            this.power = power;
            this.coordination = coordination;
        }
    }

    // ── 字段 ─────────────────────────────────────────────────

    public final float score;                    // 总分
    public final int validFrames;                // 有效对比帧数
    public final float teacherDetectRate;        // 老师识别率 0-1
    public final float studentDetectRate;        // 学生识别率 0-1
    public final float avgLagFrames;             // 平均滞后帧数
    public final boolean usedMirror;             // 是否用了镜像
    public final Map<String, Float> jointErrors; // 各关节平均误差
    public final List<TimelineIssue> timeline;   // 问题时刻（按分数从低到高）
    public final Map<String, AmplitudeCompare> amplitude;  // 幅度对比
    public final Dimensions dimensions;          // 五维度
    public final String error;                   // 失败原因

    public DuoAnalysis(float score, int validFrames,
                       float teacherDetectRate, float studentDetectRate,
                       float avgLagFrames, boolean usedMirror,
                       Map<String, Float> jointErrors,
                       List<TimelineIssue> timeline,
                       Map<String, AmplitudeCompare> amplitude,
                       Dimensions dimensions, String error) {
        this.score = score;
        this.validFrames = validFrames;
        this.teacherDetectRate = teacherDetectRate;
        this.studentDetectRate = studentDetectRate;
        this.avgLagFrames = avgLagFrames;
        this.usedMirror = usedMirror;
        this.jointErrors = jointErrors != null ? jointErrors : new LinkedHashMap<>();
        this.timeline = timeline != null ? timeline : new ArrayList<>();
        this.amplitude = amplitude != null ? amplitude : new LinkedHashMap<>();
        this.dimensions = dimensions;
        this.error = error;
    }

    public static DuoAnalysis failed(String reason) {
        return new DuoAnalysis(0f, 0, 0f, 0f, 0f, false,
                null, null, null,
                new Dimensions(0, 0, 0, 0, 0), reason);
    }

    public boolean isSuccess() {
        return error == null;
    }

    /** 采样间隔 0.5 秒，换算成秒。 */
    public float lagSeconds() {
        return avgLagFrames * 0.5f;
    }

    public String grade() {
        if (score >= 85) return "A";
        if (score >= 70) return "B";
        if (score >= 55) return "C";
        if (score >= 40) return "D";
        return "E";
    }

    public String gradeLabel() {
        switch (grade()) {
            case "A": return "动作准确";
            case "B": return "基本正确";
            case "C": return "有进步空间";
            case "D": return "需要加强";
            default:  return "继续练习";
        }
    }

    public int gradeColor() {
        switch (grade()) {
            case "A": return 0xFF51CF66;
            case "B": return 0xFF7E82F0;
            case "C": return 0xFFFFA94D;
            case "D": return 0xFFFF6B6B;
            default:  return 0xFF868E96;
        }
    }

    /** 关节英文 key → 中文名。 */
    public static String jointCn(String key) {
        switch (key) {
            case "left_elbow":     return "左肘";
            case "right_elbow":    return "右肘";
            case "left_shoulder":  return "左肩";
            case "right_shoulder": return "右肩";
            case "left_knee":      return "左膝";
            case "right_knee":     return "右膝";
            case "left_hip":       return "左髋";
            case "right_hip":      return "右髋";
            default:               return key;
        }
    }
}
