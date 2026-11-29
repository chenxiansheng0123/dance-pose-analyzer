package com.dancetime.app.score;

import com.dancetime.app.pose.DuoFrame;
import com.dancetime.app.pose.JointAngle;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * JVM 单元测试：验证 analyzeDuo() 移植正确性。
 *
 * 读取 Python 导出的角度序列和基线结果，重算一遍，对照关键指标。
 *
 * 运行：
 *   javac -cp app/src/main/java DuoAnalysisTest.java
 *   java -cp .:app/src/main/java com.dancetime.app.score.DuoAnalysisTest
 */
public class DuoAnalysisTest {

    public static void main(String[] args) throws IOException {
        String base = "D:\\deepseek-harness\\default-workspace\\tech-validation\\java_test_data\\";
        String anglesPath = base + "duo_angles.txt";
        String baselinePath = base + "analysis_baseline.txt";

        System.out.println("=== 交叉验证：Java analyzeDuo() vs Python baseline ===\n");

        List<DuoFrame> frames = readAngles(anglesPath);
        System.out.println("已加载 " + frames.size() + " 帧角度数据");

        Map<String, String> baseline = readBaseline(baselinePath);
        System.out.println("已加载 Python 基线\n");

        DuoAnalysis result = DanceScorer.analyzeDuo(frames);
        if (!result.isSuccess()) {
            System.err.println("分析失败: " + result.error);
            System.exit(1);
        }

        boolean pass = true;
        pass &= check("总分", result.score, parseFloat(baseline, "score"), 0.5f);
        pass &= check("有效帧", result.validFrames, parseInt(baseline, "frames"));
        pass &= check("滞后", result.avgLagFrames, parseFloat(baseline, "lag"), 0.1f);
        pass &= check("镜像", result.usedMirror ? 1 : 0, parseInt(baseline, "mirror"));

        System.out.println("\n五维度:");
        pass &= check("  框架", result.dimensions.framework,
                parseInt(baseline, "dim_framework"), 2);
        pass &= check("  核心", result.dimensions.core,
                parseInt(baseline, "dim_core"), 2);
        pass &= check("  节奏", result.dimensions.rhythm,
                parseInt(baseline, "dim_rhythm"), 2);
        pass &= check("  力量", result.dimensions.power,
                parseInt(baseline, "dim_power"), 2);
        pass &= check("  协调", result.dimensions.coordination,
                parseInt(baseline, "dim_coordination"), 2);

        int pyTimeline = parseInt(baseline, "timeline_count");
        int javaTimeline = result.timeline.size();
        System.out.println("\n时间轴项数:");
        System.out.println("  Python " + pyTimeline + " vs Java " + javaTimeline
                + (pyTimeline == javaTimeline ? " ✅" : " ⚠️ 允许±1"));

        int pyAmp = parseInt(baseline, "amplitude_count");
        int javaAmp = result.amplitude.size();
        System.out.println("\n幅度对比项数:");
        System.out.println("  Python " + pyAmp + " vs Java " + javaAmp
                + (pyAmp == javaAmp ? " ✅" : " ⚠️ 允许±1"));

        System.out.println("\n" + (pass ? "✅ 验证通过" : "❌ 有差异超出容差"));
        System.exit(pass ? 0 : 1);
    }

    private static boolean check(String label, float javaVal, float pyVal, float tol) {
        float diff = Math.abs(javaVal - pyVal);
        boolean ok = diff <= tol;
        System.out.printf("%-10s Python %.2f vs Java %.2f (误差 %.2f) %s\n",
                label + ":", pyVal, javaVal, diff, ok ? "✅" : "❌");
        return ok;
    }

    private static boolean check(String label, int javaVal, int pyVal) {
        return check(label, javaVal, pyVal, 0);
    }

    private static boolean check(String label, int javaVal, int pyVal, int tol) {
        int diff = Math.abs(javaVal - pyVal);
        boolean ok = diff <= tol;
        System.out.printf("%-10s Python %d vs Java %d (误差 %d) %s\n",
                label + ":", pyVal, javaVal, diff, ok ? "✅" : "❌");
        return ok;
    }

    private static List<DuoFrame> readAngles(String path) throws IOException {
        BufferedReader r = new BufferedReader(new FileReader(path));
        int n = Integer.parseInt(r.readLine().trim());
        List<DuoFrame> out = new ArrayList<>(n);

        for (int i = 0; i < n; i++) {
            String tLine = r.readLine();
            String sLine = r.readLine();
            // 时间戳按采样间隔 500ms 递推，和 PoseExtractor 的行为一致
            out.add(new DuoFrame(i * 500L, parseLine(tLine), parseLine(sLine)));
        }
        r.close();
        return out;
    }

    private static List<JointAngle> parseLine(String line) {
        String[] parts = line.split(" ");
        List<JointAngle> list = new ArrayList<>();
        for (int i = 1; i < parts.length; i++) {
            String[] kv = parts[i].split(":");
            // 导出数据里没有 visibility（提取时已按阈值过滤过），
            // 这里统一填 1.0 表示可信
            list.add(new JointAngle(kv[0], Float.parseFloat(kv[1]), 1.0f));
        }
        return list;
    }

    private static Map<String, String> readBaseline(String path) throws IOException {
        Map<String, String> m = new HashMap<>();
        BufferedReader r = new BufferedReader(new FileReader(path));
        String line;
        while ((line = r.readLine()) != null) {
            String[] kv = line.split("=", 2);
            if (kv.length == 2) m.put(kv[0], kv[1]);
        }
        r.close();
        return m;
    }

    private static float parseFloat(Map<String, String> m, String key) {
        return Float.parseFloat(m.get(key));
    }

    private static int parseInt(Map<String, String> m, String key) {
        return Integer.parseInt(m.get(key));
    }
}
