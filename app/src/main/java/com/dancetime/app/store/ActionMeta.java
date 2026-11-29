package com.dancetime.app.store;

/**
 * 标准动作的元数据。存在 JSON 里，列表页只读这部分，不加载全部帧数据。
 */
public class ActionMeta {
    public String id;
    public String name;
    public long createdAt;       // 毫秒时间戳
    public int frameCount;
    public long sampleMs;        // 采样间隔，评分时必须和用户视频一致
    public float detectionRate;  // 识别率 0-1
    public long durationMs;      // 源视频时长

    public ActionMeta() {}

    public ActionMeta(String id, String name, int frameCount,
                      long sampleMs, float detectionRate, long durationMs) {
        this.id = id;
        this.name = name;
        this.createdAt = System.currentTimeMillis();
        this.frameCount = frameCount;
        this.sampleMs = sampleMs;
        this.detectionRate = detectionRate;
        this.durationMs = durationMs;
    }

    public String summary() {
        return frameCount + " 帧 · " + (durationMs / 1000) + " 秒 · 识别率 "
                + Math.round(detectionRate * 100) + "%";
    }
}
