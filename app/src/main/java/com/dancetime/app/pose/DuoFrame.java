package com.dancetime.app.pose;

import java.util.List;

/**
 * 双人模式的一帧：包含师生双方的姿态数据。
 *
 * 和 PoseFrame 的区别：
 *   - PoseFrame: 单人，一帧只有一组关节角度
 *   - DuoFrame:  双人，一帧有两组关节角度（老师 + 学生），时序天然对齐
 */
public class DuoFrame {
    public final long timestampMs;
    public final List<JointAngle> teacherJoints;  // 老师的关节角度
    public final List<JointAngle> studentJoints;  // 学生的关节角度

    public DuoFrame(long timestampMs,
                    List<JointAngle> teacherJoints,
                    List<JointAngle> studentJoints) {
        this.timestampMs = timestampMs;
        this.teacherJoints = teacherJoints;
        this.studentJoints = studentJoints;
    }

    /**
     * 该帧是否有效（双方都被识别出来）。
     * 如果某一方未检出，仍然会记录到 DuoFrame 里，但 joints 为空列表。
     */
    public boolean isValid() {
        return !teacherJoints.isEmpty() && !studentJoints.isEmpty();
    }

    @Override
    public String toString() {
        return String.format("DuoFrame{t=%dms, teacher=%d joints, student=%d joints}",
                timestampMs, teacherJoints.size(), studentJoints.size());
    }
}
