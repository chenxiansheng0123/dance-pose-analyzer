package com.dancetime.app.score;

import java.util.HashMap;
import java.util.Map;

/**
 * 双人同视频评分结果（师生对比）。
 *
 * 和 ScoreResult 的区别：
 *   - ScoreResult:    跨视频对比，包含 DTW 对齐路径长度
 *   - DuoScoreResult: 同视频对比，包含滞后帧数、是否使用镜像
 */
public class DuoScoreResult {
    public final float score;                     // 总分 0-100
    public final Map<String, Float> jointErrors;  // 各关节平均误差（度）
    public final float avgLagFrames;              // 平均滞后帧数（负=学生慢，正=学生快）
    public final int validFrames;                 // 有效对比帧数
    public final boolean usedMirror;              // 是否使用了镜像模式
    public final String error;                    // 失败原因（成功时为 null）

    public DuoScoreResult(float score,
                          Map<String, Float> jointErrors,
                          float avgLagFrames,
                          int validFrames,
                          boolean usedMirror,
                          String error) {
        this.score = score;
        this.jointErrors = jointErrors != null ? jointErrors : new HashMap<>();
        this.avgLagFrames = avgLagFrames;
        this.validFrames = validFrames;
        this.usedMirror = usedMirror;
        this.error = error;
    }

    public static DuoScoreResult failed(String reason) {
        return new DuoScoreResult(0f, new HashMap<>(), 0f, 0, false, reason);
    }

    public boolean isSuccess() {
        return error == null;
    }

    /**
     * 获取滞后时间（秒），基于采样间隔 0.5 秒。
     * 负数表示学生慢（滞后），正数表示学生快（超前）。
     */
    public float getLagSeconds() {
        return avgLagFrames * 0.5f;
    }

    /**
     * 滞后诊断文本。
     */
    public String getLagDescription() {
        float lagSec = getLagSeconds();
        if (Math.abs(lagSec) < 0.3f) {
            return "节奏同步良好";
        } else if (lagSec < 0) {
            return String.format("动作慢了约 %.1f 秒，需要提前起步", -lagSec);
        } else {
            return String.format("动作快了约 %.1f 秒，可以稍微放慢", lagSec);
        }
    }

    /**
     * 镜像说明文本。
     */
    public String getMirrorDescription() {
        return usedMirror
                ? "检测到镜像示范（老师右手 = 你的左手），已自动修正"
                : "正常示范（老师右手 = 你的右手）";
    }
}
