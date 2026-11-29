package com.dancetime.app.score;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * 把数值化的评分结果翻译成人能看懂的建议。
 * 移植自 Python feedback_generator.py。
 */
public class FeedbackGenerator {

    /** 关节名 → 中文显示名 + 动作描述 */
    private static String[] jointInfo(String name) {
        switch (name) {
            case "left_elbow":     return new String[]{"左肘", "手臂弯曲幅度"};
            case "right_elbow":    return new String[]{"右肘", "手臂弯曲幅度"};
            case "left_shoulder":  return new String[]{"左肩", "手臂抬起角度"};
            case "right_shoulder": return new String[]{"右肩", "手臂抬起角度"};
            case "left_knee":      return new String[]{"左膝", "腿部弯曲幅度"};
            case "right_knee":     return new String[]{"右膝", "腿部弯曲幅度"};
            case "left_hip":       return new String[]{"左髋", "身体倾斜角度"};
            case "right_hip":      return new String[]{"右髋", "身体倾斜角度"};
            default:               return new String[]{name, "关节角度"};
        }
    }

    /** 误差分级 */
    private static String levelOf(float errorDeg) {
        if (errorDeg < 8f)  return "good";
        if (errorDeg < 18f) return "minor";
        if (errorDeg < 30f) return "moderate";
        return "major";
    }

    public static class Item {
        public final String joint;      // 左肘
        public final String aspect;     // 手臂弯曲幅度
        public final float errorDeg;
        public final String level;      // good/minor/moderate/major
        public final String text;

        Item(String joint, String aspect, float errorDeg, String level, String text) {
            this.joint = joint;
            this.aspect = aspect;
            this.errorDeg = errorDeg;
            this.level = level;
            this.text = text;
        }
    }

    public static class Feedback {
        public String summary;
        public List<Item> strengths   = new ArrayList<>();
        public List<Item> improvements = new ArrayList<>();
    }

    public static Feedback generate(ScoreResult result) {
        Feedback fb = new Feedback();

        if (!result.isSuccess() || result.jointAvgErrors == null) {
            fb.summary = result.error != null ? result.error : "评分失败";
            return fb;
        }

        // 按误差从小到大排序，小的是优点，大的是待改进
        List<Map.Entry<String, Float>> entries =
                new ArrayList<>(result.jointAvgErrors.entrySet());
        entries.sort(Comparator.comparing(Map.Entry::getValue));

        for (Map.Entry<String, Float> e : entries) {
            String[] info = jointInfo(e.getKey());
            float err = e.getValue();
            String level = levelOf(err);
            String degStr = String.format("%.1f°", err);

            if ("good".equals(level)) {
                fb.strengths.add(new Item(info[0], info[1], err, level,
                        info[0] + "基本到位，平均角度误差 " + degStr));
            } else {
                String advice;
                switch (level) {
                    case "minor":
                        advice = info[0] + "稍有偏差，注意" + info[1] + "，平均差 " + degStr;
                        break;
                    case "moderate":
                        advice = info[0] + "偏差较明显，" + info[1] + "需要调整，平均差 " + degStr;
                        break;
                    default:
                        advice = info[0] + "偏差很大，重点练习" + info[1] + "，平均差 " + degStr;
                }
                fb.improvements.add(new Item(info[0], info[1], err, level, advice));
            }
        }

        // 总结
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("整体得分 %.1f/100（%s）", result.score, result.gradeLabel()));
        if (!fb.improvements.isEmpty()) {
            Item worst = fb.improvements.get(fb.improvements.size() - 1);
            sb.append("，偏差最大的是").append(worst.joint)
              .append(String.format("，平均 %.1f°", worst.errorDeg));
        }
        if (!fb.strengths.isEmpty()) {
            sb.append("，").append(fb.strengths.size()).append(" 个关节已基本到位");
        }
        sb.append("。");
        fb.summary = sb.toString();

        return fb;
    }
}
