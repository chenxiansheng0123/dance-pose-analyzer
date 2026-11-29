package com.dancetime.app.pose;

/**
 * 一帧里某个关节的角度数据。
 * 轻量 POJO，可以序列化到 JSON 存储为标准动作。
 */
public class JointAngle {
    public final String name;
    public final float angleDeg;  // 0-180
    public final float visibility; // MediaPipe 置信度 0-1

    public JointAngle(String name, float angleDeg, float visibility) {
        this.name = name;
        this.angleDeg = angleDeg;
        this.visibility = visibility;
    }
}
