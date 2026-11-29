package com.dancetime.app.ui;

import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.dancetime.app.R;
import com.dancetime.app.pose.DuoExtractResult;
import com.dancetime.app.pose.DuoFrame;
import com.dancetime.app.pose.PoseExtractor;
import com.dancetime.app.score.DanceScorer;
import com.dancetime.app.score.DuoAnalysis;
import com.google.android.material.button.MaterialButton;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 双人同视频评分界面。
 *
 * 收到视频 URI + 两个 ROI，然后：
 *   1. 提取师生双人姿态序列
 *   2. DanceScorer.analyzeDuo() 详细分析
 *   3. 直接跳转到 AI 报告页（不再显示技术性的角度误差）
 */
public class DuoScoreActivity extends AppCompatActivity {

    private static final int PICK_VIDEO = 4001;

    private TextView tvStatus;
    private ProgressBar progress;
    private MaterialButton btnPickVideo, btnRetry;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private DuoAnalysis lastAnalysis;  // 保存最近一次分析结果，供报告页使用
    private Bitmap coverImage;         // 视频封面，传给报告页用于 AI 视觉描述
    private Uri lastVideoUri;          // 视频地址，报告页用于片段播放

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_duo_score);

        tvStatus     = findViewById(R.id.tv_status);
        progress     = findViewById(R.id.progress);
        btnPickVideo = findViewById(R.id.btn_pick_video);
        btnRetry     = findViewById(R.id.btn_retry);

        btnRetry.setVisibility(View.GONE);

        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle("师生对比评分");
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        btnPickVideo.setOnClickListener(v -> pickVideo());
        btnRetry.setOnClickListener(v -> {
            btnRetry.setVisibility(View.GONE);
            btnPickVideo.setVisibility(View.VISIBLE);
            tvStatus.setText("选择包含老师和你的视频");
            if (coverImage != null) {
                coverImage.recycle();
                coverImage = null;
            }
            lastVideoUri = null;
        });

        tvStatus.setText("选择一个包含老师示范和你跳舞的视频\n（例如：你在教室里跟老师一起跳的录像）");
    }

    private void pickVideo() {
        // 用 ACTION_GET_CONTENT 保留各家系统相册的网格选择界面。
        // 它给的读权限是临时的、绑在本 Activity 上，所以下面要把视频
        // 复制到应用私有缓存，播放时才不受权限生命周期影响。
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("video/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivityForResult(Intent.createChooser(i, "选择师生同框视频"), PICK_VIDEO);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK_VIDEO && resultCode == RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri == null) return;
            // 先进入框选界面让用户框选师生位置
            Intent roiIntent = new Intent(this, RoiSelectorActivity.class);
            roiIntent.putExtra(RoiSelectorActivity.EXTRA_VIDEO_URI, uri.toString());
            startActivityForResult(roiIntent, 4002);
        }
        if (requestCode == 4002 && resultCode == RESULT_OK && data != null) {
            String uriStr = data.getStringExtra(RoiSelectorActivity.EXTRA_VIDEO_URI);
            int vw = data.getIntExtra(RoiSelectorActivity.EXTRA_VIDEO_WIDTH, 1280);
            int vh = data.getIntExtra(RoiSelectorActivity.EXTRA_VIDEO_HEIGHT, 720);
            int[] tRoi = data.getIntArrayExtra(RoiSelectorActivity.EXTRA_TEACHER_ROI);
            int[] sRoi = data.getIntArrayExtra(RoiSelectorActivity.EXTRA_STUDENT_ROI);
            if (uriStr != null && tRoi != null && sRoi != null) {
                runScoring(Uri.parse(uriStr), tRoi, sRoi);
            }
        }
    }

    private void runScoring(Uri videoUri, int[] teacherRoi, int[] studentRoi) {
        btnPickVideo.setVisibility(View.GONE);
        btnRetry.setVisibility(View.GONE);
        progress.setVisibility(View.VISIBLE);
        tvStatus.setText("正在加载 AI 模型...");

        executor.execute(() -> {
            try {
                // 1. 把原视频复制到应用缓存，这样权限不受 Activity 生命周期限制
                runOnUiThread(() -> tvStatus.setText("准备视频..."));
                java.io.File cacheDir = getCacheDir();
                java.io.File cachedVideo = new java.io.File(cacheDir, "temp_duo_video.mp4");
                try (java.io.InputStream in = getContentResolver().openInputStream(videoUri);
                     java.io.OutputStream out = new java.io.FileOutputStream(cachedVideo)) {
                    if (in == null) throw new java.io.IOException("无法打开视频");
                    byte[] buf = new byte[8192];
                    int len;
                    while ((len = in.read(buf)) > 0) out.write(buf, 0, len);
                }
                lastVideoUri = Uri.fromFile(cachedVideo);  // 保存缓存文件 URI，报告页用于播放

                runOnUiThread(() -> tvStatus.setText("识别老师和学生的姿态关键点..."));
                PoseExtractor extractor = new PoseExtractor(this);
                DuoExtractResult extractResult = extractor.extractDuo(
                        this, videoUri, teacherRoi, studentRoi, 500L);
                extractor.close();

                List<DuoFrame> frames = extractResult.frames;
                coverImage = extractResult.coverImage;  // 保存封面，传给报告页

                long validCount = frames.stream().filter(DuoFrame::isValid).count();
                runOnUiThread(() -> tvStatus.setText(
                        "分析完成 " + validCount + "/" + frames.size() + " 帧，计算评分..."));

                // 详细分析：除了总分，还算时间轴问题、幅度对比、五维度，
                // 这些是生成 AI 报告的原料
                DuoAnalysis analysis = DanceScorer.analyzeDuo(frames);
                lastAnalysis = analysis;

                // 识别完成后直接进入 AI 报告页。
                // 中间不再显示"左肘基本到位，平均角度误差 5.2°"这类技术性反馈——
                // 用户看不懂，也不关心角度数值，直接给他能照做的建议。
                runOnUiThread(() -> {
                    progress.setVisibility(View.GONE);
                    tvStatus.setText("分析完成，正在生成报告...");

                    ReportActivity.setPendingAnalysis(analysis);
                    ReportActivity.setCoverImage(coverImage);
                    ReportActivity.setVideoUri(lastVideoUri);
                    startActivity(new Intent(this, ReportActivity.class));
                    finish();
                });

            } catch (Exception e) {
                runOnUiThread(() -> {
                    progress.setVisibility(View.GONE);
                    tvStatus.setText("分析失败：" + e.getMessage());
                    btnRetry.setVisibility(View.VISIBLE);
                });
            }
        });
    }

    @Override
    public boolean onSupportNavigateUp() { finish(); return true; }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdown();
        if (coverImage != null) {
            coverImage.recycle();
            coverImage = null;
        }
    }
}
