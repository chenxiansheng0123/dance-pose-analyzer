package com.dancetime.app.pose;

import android.graphics.Bitmap;

import java.util.List;

/**
 * 双人姿态提取结果，包含帧序列和封面图。
 */
public class DuoExtractResult {
    public final List<DuoFrame> frames;
    public final Bitmap coverImage;  // 中间帧作为封面，用于 AI 视觉描述

    public DuoExtractResult(List<DuoFrame> frames, Bitmap coverImage) {
        this.frames = frames;
        this.coverImage = coverImage;
    }
}
