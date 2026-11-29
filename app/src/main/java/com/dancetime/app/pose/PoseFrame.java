package com.dancetime.app.pose;

import java.util.ArrayList;
import java.util.List;

/**
 * 一帧里所有关节角度的快照。
 */
public class PoseFrame {
    // MediaPipe 33 个关键点索引（和 Python 版保持一致）
    public static final int NOSE        = 0;
    public static final int L_SHOULDER  = 11;
    public static final int R_SHOULDER  = 12;
    public static final int L_ELBOW     = 13;
    public static final int R_ELBOW     = 14;
    public static final int L_WRIST     = 15;
    public static final int R_WRIST     = 16;
    public static final int L_HIP       = 23;
    public static final int R_HIP       = 24;
    public static final int L_KNEE      = 25;
    public static final int R_KNEE      = 26;
    public static final int L_ANKLE     = 27;
    public static final int R_ANKLE     = 28;

    public static final float MIN_VISIBILITY = 0.5f;

    public final long timestampMs;
    public final List<JointAngle> joints;

    public PoseFrame(long timestampMs, List<JointAngle> joints) {
        this.timestampMs = timestampMs;
        this.joints = joints;
    }

    /**
     * 计算三点在中间点处的夹角（2D，单位：度）。
     * a, b, c 是归一化坐标 [0,1]，b 是顶点。
     */
    public static float calcAngle(float[] a, float[] b, float[] c) {
        float v1x = a[0] - b[0], v1y = a[1] - b[1];
        float v2x = c[0] - b[0], v2y = c[1] - b[1];
        float dot  = v1x * v2x + v1y * v2y;
        float mag1 = (float) Math.sqrt(v1x * v1x + v1y * v1y);
        float mag2 = (float) Math.sqrt(v2x * v2x + v2y * v2y);
        if (mag1 < 1e-6f || mag2 < 1e-6f) return 0f;
        float cosA = Math.max(-1f, Math.min(1f, dot / (mag1 * mag2)));
        return (float) Math.toDegrees(Math.acos(cosA));
    }

    /**
     * 从 MediaPipe 结果里提取所有关节角度。
     *
     * @param lms 33 个关键点列表，每项是 float[]{x, y, vis}
     */
    public static PoseFrame fromLandmarks(long timestampMs, List<float[]> lms) {
        List<JointAngle> joints = new ArrayList<>();

        // 8 个关键关节（和 Python pose_scorer.py 完全一致）
        addJoint(joints, lms, "left_elbow",    L_SHOULDER, L_ELBOW,  L_WRIST);
        addJoint(joints, lms, "right_elbow",   R_SHOULDER, R_ELBOW,  R_WRIST);
        addJoint(joints, lms, "left_shoulder", L_ELBOW,   L_SHOULDER, L_HIP);
        addJoint(joints, lms, "right_shoulder",R_ELBOW,   R_SHOULDER, R_HIP);
        addJoint(joints, lms, "left_knee",     L_HIP,     L_KNEE,   L_ANKLE);
        addJoint(joints, lms, "right_knee",    R_HIP,     R_KNEE,   R_ANKLE);
        addJoint(joints, lms, "left_hip",      L_SHOULDER, L_HIP,   L_KNEE);
        addJoint(joints, lms, "right_hip",     R_SHOULDER, R_HIP,   R_KNEE);

        return new PoseFrame(timestampMs, joints);
    }

    private static void addJoint(List<JointAngle> out, List<float[]> lms,
                                  String name, int p1, int p2, int p3) {
        if (p1 >= lms.size() || p2 >= lms.size() || p3 >= lms.size()) return;
        float[] a = lms.get(p1), b = lms.get(p2), c = lms.get(p3);
        // 三个点置信度都够才参与计算
        if (a[2] < MIN_VISIBILITY || b[2] < MIN_VISIBILITY || c[2] < MIN_VISIBILITY) return;
        float angle = calcAngle(a, b, c);
        float vis = Math.min(a[2], Math.min(b[2], c[2]));
        out.add(new JointAngle(name, angle, vis));
    }
}
