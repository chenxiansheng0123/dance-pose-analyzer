package com.dancetime.app.score;

import java.util.Map;

public class ScoreResult {
    public final float score;             // 0-100
    public final Map<String, Float> jointAvgErrors; // 关节名 → 平均角度误差（度）
    public final int alignedPairs;
    public final String error;            // 非 null 表示失败

    public ScoreResult(float score, Map<String, Float> jointAvgErrors,
                       int alignedPairs, String error) {
        this.score = score;
        this.jointAvgErrors = jointAvgErrors;
        this.alignedPairs = alignedPairs;
        this.error = error;
    }

    public static ScoreResult failed(String reason) {
        return new ScoreResult(0f, null, 0, reason);
    }

    public boolean isSuccess() { return error == null; }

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

    /** 分数对应的颜色（ARGB） */
    public int gradeColor() {
        switch (grade()) {
            case "A": return 0xFF51CF66;
            case "B": return 0xFF7E82F0;
            case "C": return 0xFFFFA94D;
            case "D": return 0xFFFF6B6B;
            default:  return 0xFF868E96;
        }
    }
}
