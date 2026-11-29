package com.dancetime.app.report;

import com.dancetime.app.score.DuoAnalysis;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 降级报告生成器 —— API 失败或断网时的本地模板。
 *
 * 文案风格和 LLM 版保持一致：用跳舞的语言和比喻，不出现角度、百分比。
 * 代价是句式固定、变化少，但读起来不会像仪器报告。
 */
public class FallbackReportGenerator {

    public static DanceReport generate(DuoAnalysis a) {
        return new DanceReport(
                buildSummary(a),
                buildKeyPoints(a),
                buildIssues(a),
                buildDimensions(a),
                buildClosing(a),
                true);
    }

    // ── 综合评价 ─────────────────────────────────────────────

    private static String buildSummary(DuoAnalysis a) {
        StringBuilder sb = new StringBuilder();

        // 先挑最高分的维度夸一句
        String best = bestDimension(a);
        switch (best) {
            case "rhythm":
                sb.append("你跟音乐的默契感很好，身体几乎是贴着节拍走的。"); break;
            case "core":
                sb.append("你的身体中段很稳，动作过程中没有散掉，这是很好的底子。"); break;
            case "framework":
                sb.append("你的动作已经能撑开，框架感有了。"); break;
            case "power":
                sb.append("你的发力有想法，动作能打出去。"); break;
            default:
                sb.append("你左右两边的协调性不错，看着是一个整体。"); break;
        }

        // 再说最弱的维度
        String worst = worstDimension(a);
        switch (worst) {
            case "framework":
                sb.append("接下来把身体再撑开一点，现在动作还缩在身边，像穿了小一号的衣服。"); break;
            case "core":
                sb.append("接下来注意把核心收住，动作中段容易松，力就泄掉了。"); break;
            case "rhythm":
                sb.append("接下来把注意力放在跟拍上，动作总是慢半拍，气势就弱了。"); break;
            case "power":
                sb.append("接下来找一找发力的脆劲，现在动作像在比划，还没真正打出去。"); break;
            default:
                sb.append("接下来让左右两边用同一把尺子，现在两侧各做各的，画面会不平衡。"); break;
        }

        return sb.toString();
    }

    private static List<String> buildKeyPoints(DuoAnalysis a) {
        // 按维度分数从低到高，取最需要改的 3 个
        List<Map.Entry<String, Integer>> sorted = sortedDimensions(a);
        List<String> kp = new ArrayList<>();
        for (int i = 0; i < Math.min(3, sorted.size()); i++) {
            switch (sorted.get(i).getKey()) {
                case "framework":    kp.add("把身体框架撑开"); break;
                case "core":         kp.add("核心收住别松劲"); break;
                case "rhythm":       kp.add("动作踩在拍子上"); break;
                case "power":        kp.add("发力要脆要有根"); break;
                case "coordination": kp.add("左右两边一碗水端平"); break;
            }
        }
        return kp;
    }

    // ── 问题卡片 ─────────────────────────────────────────────

    private static List<DanceReport.Issue> buildIssues(DuoAnalysis a) {
        List<DanceReport.Issue> issues = new ArrayList<>();

        // 先从时间轴挑分数最低的时刻，这些是最具体的问题
        for (DuoAnalysis.TimelineIssue t : a.timeline) {
            if (issues.size() >= 3) break;
            if (t.joints.isEmpty()) continue;

            String part = bodyPartCn(t.joints.get(0).joint);
            String timeRange = String.format(Locale.US, "约第 %.1f 秒", t.timeSec);

            issues.add(new DanceReport.Issue(
                    part + "跑出了轨道",
                    timeRange,
                    "这一下" + part + "没走在该走的线上，和老师的方向差开了，"
                            + "动作一散，后面就接不住。",
                    "把这一句单独循环，先用一半速度做，盯着" + part
                            + "的方向慢慢对位，能对上了再回到原速。"));
        }

        // 再从幅度对比补充全程性的问题
        for (Map.Entry<String, DuoAnalysis.AmplitudeCompare> e : a.amplitude.entrySet()) {
            if (issues.size() >= 4) break;
            float ratio = e.getValue().ratio;
            if (Math.abs(ratio - 1.0f) < 0.35f) continue;  // 差得不多就不说

            String part = bodyPartCn(e.getKey());
            if (ratio < 1.0f) {
                issues.add(new DanceReport.Issue(
                        part + "没打开",
                        "",
                        part + "全程都收着做，没有送到终点，"
                                + "像是伸手拿东西却在半路停住了。",
                        "对着镜子把" + part + "的动作做到极限再定住 3 秒，"
                                + "一组 8 次做 3 组，先让身体记住『到位』是什么感觉。"));
            } else {
                issues.add(new DanceReport.Issue(
                        part + "用力过头",
                        "",
                        part + "甩得比老师大一圈，像没关好的窗户往外飘，"
                                + "动作的线条就模糊了。",
                        "练的时候在" + part + "附近留一个假想的边界，"
                                + "慢速做 10 次，体会『收住』比『甩开』更难。"));
            }
        }

        return issues;
    }

    // ── 五维度点评 ───────────────────────────────────────────

    private static Map<String, String> buildDimensions(DuoAnalysis a) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("framework", pick(a.dimensions.framework,
                "身体撑得很开，气场已经出来了。",
                "框架有了，再往外送一点会更有分量。",
                "身体还裹得紧，像衣服小了一号。"));
        m.put("core", pick(a.dimensions.core,
                "中段稳得像拧紧的毛巾，这是很好的支点。",
                "核心基本收着，个别地方会松一下。",
                "核心容易散，动作到一半力就泄了。"));
        m.put("rhythm", pick(a.dimensions.rhythm,
                "耳朵里像装了节拍器，音乐一响身体就跟上。",
                "拍子基本踩得住，偶尔慢一点。",
                "动作总是慢半拍，跟拍还要多练。"));
        m.put("power", pick(a.dimensions.power,
                "发力干脆，动作是打出去的不是比划的。",
                "力量有了，收放之间还能再脆一点。",
                "动作像在比划，爆发感还没点燃。"));
        m.put("coordination", pick(a.dimensions.coordination,
                "左右像一股绳，整体感很强。",
                "两边基本对称，细看有一点差。",
                "左右各自为政，需要拧成一股绳。"));
        return m;
    }

    private static String pick(int score, String good, String ok, String poor) {
        if (score >= 80) return good;
        if (score >= 60) return ok;
        return poor;
    }

    private static String buildClosing(DuoAnalysis a) {
        if (a.score >= 85) {
            return "这一条已经很完整了，保持这个状态，继续往细节里抠。";
        } else if (a.score >= 70) {
            return "底子已经打好，剩下的是把每个动作做满，慢慢来。";
        } else {
            return "别着急，先把一句一句抠清楚，比整段跑十遍管用。";
        }
    }

    // ── 工具 ─────────────────────────────────────────────────

    /** 关节 key → 跳舞时会说的身体部位名。 */
    private static String bodyPartCn(String key) {
        switch (key) {
            case "left_elbow":     return "左手肘";
            case "right_elbow":    return "右手肘";
            case "left_shoulder":  return "左肩";
            case "right_shoulder": return "右肩";
            case "left_knee":      return "左膝";
            case "right_knee":     return "右膝";
            case "left_hip":       return "左髋";
            case "right_hip":      return "右髋";
            default:               return "这个部位";
        }
    }

    private static List<Map.Entry<String, Integer>> sortedDimensions(DuoAnalysis a) {
        Map<String, Integer> m = new LinkedHashMap<>();
        m.put("framework", a.dimensions.framework);
        m.put("core", a.dimensions.core);
        m.put("rhythm", a.dimensions.rhythm);
        m.put("power", a.dimensions.power);
        m.put("coordination", a.dimensions.coordination);
        List<Map.Entry<String, Integer>> list = new ArrayList<>(m.entrySet());
        list.sort((x, y) -> Integer.compare(x.getValue(), y.getValue()));
        return list;
    }

    private static String worstDimension(DuoAnalysis a) {
        return sortedDimensions(a).get(0).getKey();
    }

    private static String bestDimension(DuoAnalysis a) {
        List<Map.Entry<String, Integer>> list = sortedDimensions(a);
        return list.get(list.size() - 1).getKey();
    }
}
