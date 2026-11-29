package com.dancetime.app.pose;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.util.Log;

import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.framework.image.MPImage;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker;
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarkerResult;

import java.io.Closeable;
import java.util.ArrayList;
import java.util.List;

/**
 * 从视频逐帧提取姿态关键点，支持单人模式（全帧）和双人模式（ROI 裁剪）。
 *
 * 双人模式工作方式：
 *   每帧分别裁出老师框和学生框 → 各自单独推理 → 坐标换算回原图 → 存成 DuoFrame
 *
 * 为什么不用 setNumPoses(2)：
 *   MediaPipe Pose 本质是单人模型，num_poses 参数不可靠。
 *   实测：同一帧两个人清晰可见，num_poses=2 仍然只返回 1 人。
 *   裁剪方案让每次推理只看一个人，识别率从 ~62% 提升到 100%。
 */
public class PoseExtractor implements Closeable {

    private static final String TAG = "PoseExtractor";
    private static final String MODEL_FILE = "pose_landmarker.task";
    private static final long DEFAULT_SAMPLE_MS = 500L;
    private static final int MAX_FRAMES = 400;

    private final PoseLandmarker landmarker;

    public PoseExtractor(Context context) throws Exception {
        BaseOptions baseOptions = BaseOptions.builder()
                .setModelAssetPath(MODEL_FILE)
                .build();
        PoseLandmarker.PoseLandmarkerOptions options =
                PoseLandmarker.PoseLandmarkerOptions.builder()
                        .setBaseOptions(baseOptions)
                        .setNumPoses(1)
                        .setRunningMode(RunningMode.IMAGE)
                        .setMinPoseDetectionConfidence(0.4f)
                        .setMinPosePresenceConfidence(0.4f)
                        .setMinTrackingConfidence(0.4f)
                        .build();
        landmarker = PoseLandmarker.createFromOptions(context, options);
        Log.d(TAG, "PoseLandmarker ready");
    }

    // ── 单人模式（原有功能，向后兼容） ───────────────────────

    public List<PoseFrame> extract(Context context, Uri videoUri,
                                    long sampleMs) throws Exception {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(context, videoUri);
            String durationStr = retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_DURATION);
            long durationMs = durationStr != null ? Long.parseLong(durationStr) : 0L;
            if (durationMs == 0) throw new Exception("无法读取视频时长");

            List<PoseFrame> frames = new ArrayList<>();
            int attempts = 0;
            for (long t = 0; t < durationMs && frames.size() < MAX_FRAMES; t += sampleMs) {
                Bitmap bmp = retriever.getFrameAtTime(t * 1000L,
                        MediaMetadataRetriever.OPTION_CLOSEST);
                if (bmp == null) continue;
                attempts++;
                PoseFrame pf = detectOnBitmap(bmp, t);
                bmp.recycle();
                if (pf != null && !pf.joints.isEmpty()) frames.add(pf);
            }

            if (frames.isEmpty())
                throw new Exception("视频中未识别到人体（采样 " + attempts + " 帧，0 帧检出）。"
                        + "请确认画面中有完整的人体、光线充足、单人出镜。");
            return frames;
        } finally {
            retriever.release();
        }
    }

    public List<PoseFrame> extract(Context context, Uri videoUri) throws Exception {
        return extract(context, videoUri, DEFAULT_SAMPLE_MS);
    }

    // ── 双人模式（师生 ROI 裁剪） ─────────────────────────────

    /**
     * 提取师生双人姿态序列。
     *
     * @param context    应用 Context
     * @param videoUri   视频 URI
     * @param teacherRoi 老师区域 [x, y, w, h]（像素坐标，相对原始帧）
     * @param studentRoi 学生区域 [x, y, w, h]
     * @param sampleMs   采样间隔（毫秒）
     * @return DuoFrame 列表，每项包含该帧的师生双人姿态
     */
    public DuoExtractResult extractDuo(Context context, Uri videoUri,
                                        int[] teacherRoi, int[] studentRoi,
                                        long sampleMs) throws Exception {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        Bitmap coverImage = null;
        try {
            retriever.setDataSource(context, videoUri);
            String durationStr = retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_DURATION);
            long durationMs = durationStr != null ? Long.parseLong(durationStr) : 0L;
            if (durationMs == 0) throw new Exception("无法读取视频时长");

            // 读取实际分辨率（用于坐标换算）
            String wStr = retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
            String hStr = retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
            int vidW = wStr != null ? Integer.parseInt(wStr) : 0;
            int vidH = hStr != null ? Integer.parseInt(hStr) : 0;
            if (vidW == 0 || vidH == 0) throw new Exception("无法读取视频分辨率");

            List<DuoFrame> frames = new ArrayList<>();
            int tDetected = 0, sDetected = 0, attempts = 0;

            // 预估总采样帧数，用来定位"中间那一帧"做封面。
            // 取中间而不是第一帧：开头常常是静止站姿或片头，
            // 中段更可能拍到动作真正展开的样子。
            int estimatedFrames = (int) (durationMs / sampleMs);
            int coverTargetIdx = Math.max(0, estimatedFrames / 2);
            int frameIdx = 0;

            for (long t = 0; t < durationMs && frames.size() < MAX_FRAMES; t += sampleMs) {
                Bitmap bmp = retriever.getFrameAtTime(t * 1000L,
                        MediaMetadataRetriever.OPTION_CLOSEST);
                if (bmp == null) continue;
                attempts++;

                // 获取实际解码出来的帧尺寸（可能和视频元数据不同）
                int bmpW = bmp.getWidth(), bmpH = bmp.getHeight();

                List<JointAngle> teacherJoints = detectInRoi(bmp, teacherRoi, bmpW, bmpH, t);
                List<JointAngle> studentJoints = detectInRoi(bmp, studentRoi, bmpW, bmpH, t);

                boolean bothDetected = teacherJoints != null && studentJoints != null;
                // 封面要双方都识别到，否则图里可能缺人，视觉描述会跑偏。
                // 到了目标位置就取，之后不再替换。
                if (bothDetected && coverImage == null && frameIdx >= coverTargetIdx) {
                    coverImage = scaleForUpload(bmp);
                }
                frameIdx++;

                bmp.recycle();

                if (teacherJoints != null) tDetected++;
                if (studentJoints != null) sDetected++;

                frames.add(new DuoFrame(t,
                        teacherJoints != null ? teacherJoints : new ArrayList<>(),
                        studentJoints != null ? studentJoints : new ArrayList<>()));
            }

            // 兜底：如果一直没取到（比如中后段双方都没同时检出），
            // 回头从视频中点硬取一帧，哪怕识别不全也比没有封面好
            if (coverImage == null) {
                Bitmap mid = retriever.getFrameAtTime(durationMs * 500L,
                        MediaMetadataRetriever.OPTION_CLOSEST);
                if (mid != null) {
                    coverImage = scaleForUpload(mid);
                    mid.recycle();
                }
            }

            Log.d(TAG, String.format("Duo extract: %d frames, teacher=%.0f%%, student=%.0f%%",
                    frames.size(),
                    attempts > 0 ? tDetected * 100f / attempts : 0f,
                    attempts > 0 ? sDetected * 100f / attempts : 0f));

            if (tDetected == 0 && sDetected == 0)
                throw new Exception("两个区域都未识别到人体，请重新框选。");
            if (tDetected == 0)
                throw new Exception("老师区域未识别到人体，请重新框选老师位置。");
            if (sDetected == 0)
                throw new Exception("学生区域未识别到人体，请重新框选学生位置。");

            return new DuoExtractResult(frames, coverImage);
        } catch (Exception e) {
            if (coverImage != null) coverImage.recycle();
            throw e;
        } finally {
            retriever.release();
        }
    }

    /**
     * 在 Bitmap 的 ROI 区域内推理，把坐标换算回原图归一化坐标。
     *
     * @param roi [x, y, w, h]（像素）
     * @return 关节角度列表，如果未检测到人则返回 null
     */
    private List<JointAngle> detectInRoi(Bitmap bmp, int[] roi,
                                          int bmpW, int bmpH, long timestampMs) {
        int rx = Math.max(0, Math.min(roi[0], bmpW - 1));
        int ry = Math.max(0, Math.min(roi[1], bmpH - 1));
        int rx2 = Math.max(0, Math.min(roi[0] + roi[2], bmpW));
        int ry2 = Math.max(0, Math.min(roi[1] + roi[3], bmpH));
        if (rx2 <= rx || ry2 <= ry) return null;

        Bitmap crop = Bitmap.createBitmap(bmp, rx, ry, rx2 - rx, ry2 - ry);
        int cw = crop.getWidth(), ch = crop.getHeight();

        MPImage mpImage = new BitmapImageBuilder(crop).build();
        PoseLandmarkerResult result = landmarker.detect(mpImage);
        crop.recycle();

        if (result.landmarks().isEmpty()) return null;

        // 把裁剪内的归一化坐标换算回原图归一化坐标
        var raw = result.landmarks().get(0);
        List<float[]> lms = new ArrayList<>(raw.size());
        for (var lm : raw) {
            float origX = (rx + lm.x() * cw) / bmpW;
            float origY = (ry + lm.y() * ch) / bmpH;
            lms.add(new float[]{origX, origY, lm.visibility().orElse(0f)});
        }

        return PoseFrame.fromLandmarks(timestampMs, lms).joints;
    }

    // ── 单帧推理（原有） ──────────────────────────────────────

    public PoseFrame detectOnBitmap(Bitmap bitmap, long timestampMs) {
        MPImage mpImage = new BitmapImageBuilder(bitmap).build();
        PoseLandmarkerResult result = landmarker.detect(mpImage);
        if (result.landmarks().isEmpty()) return null;

        var raw = result.landmarks().get(0);
        List<float[]> lms = new ArrayList<>(raw.size());
        for (var lm : raw) {
            lms.add(new float[]{lm.x(), lm.y(), lm.visibility().orElse(0f)});
        }
        return PoseFrame.fromLandmarks(timestampMs, lms);
    }

    /**
     * 缩放封面图到合适尺寸，避免 base64 过大。
     * 目标：短边 480px，压缩后约 50-100KB。
     */
    private Bitmap scaleForUpload(Bitmap src) {
        int w = src.getWidth(), h = src.getHeight();
        int targetShort = 480;
        
        if (Math.min(w, h) <= targetShort) {
            // 本身就小，直接拷贝
            return src.copy(src.getConfig(), false);
        }
        
        float scale = w < h
                ? (float) targetShort / w
                : (float) targetShort / h;
        int newW = Math.round(w * scale);
        int newH = Math.round(h * scale);
        
        return Bitmap.createScaledBitmap(src, newW, newH, true);
    }

    @Override
    public void close() {
        if (landmarker != null) {
            try { landmarker.close(); } catch (Exception ignored) {}
        }
    }
}
