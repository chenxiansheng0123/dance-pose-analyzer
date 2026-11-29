package com.dancetime.app.ui;

import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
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
import com.dancetime.app.score.DuoScoreResult;
import com.dancetime.app.score.FeedbackGenerator;
import com.google.android.material.button.MaterialButton;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 双人同视频评分界面。
 *
 * 收到视频 URI + 两个 ROI，然后：
 *   1. 提取师生双人姿态序列
 *   2. DanceScorer.scoreDuo() 评分（含镜像 + 滞后补偿）
 *   3. 显示结果
 */
public class DuoScoreActivity extends AppCompatActivity {

    private static final int PICK_VIDEO = 4001;

    private TextView tvStatus, tvScore, tvGrade, tvSummary, tvDetails, tvLag, tvMirror;
    private View cardResult;
    private ProgressBar progress;
    private MaterialButton btnPickVideo, btnRetry, btnViewReport;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private DuoAnalysis lastAnalysis;  // 保存最近一次分析结果，供报告页使用
    private Bitmap coverImage;         // 视频封面，传给报告页用于 AI 视觉描述
    private Uri lastVideoUri;          // 视频地址，报告页用于片段播放

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_duo_score);

        tvStatus     = findViewById(R.id.tv_status);
        tvScore      = findViewById(R.id.tv_score);
        tvGrade      = findViewById(R.id.tv_grade);
        tvSummary    = findViewById(R.id.tv_summary);
        tvDetails    = findViewById(R.id.tv_details);
        tvLag        = findViewById(R.id.tv_lag);
        tvMirror     = findViewById(R.id.tv_mirror);
        cardResult   = findViewById(R.id.card_result);
        progress     = findViewById(R.id.progress);
        btnPickVideo = findViewById(R.id.btn_pick_video);
        btnRetry     = findViewById(R.id.btn_retry);
        btnViewReport = findViewById(R.id.btn_view_report);

        cardResult.setVisibility(View.GONE);
        btnRetry.setVisibility(View.GONE);
        btnViewReport.setVisibility(View.GONE);

        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle("师生对比评分");
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        btnPickVideo.setOnClickListener(v -> pickVideo());
        btnRetry.setOnClickListener(v -> {
            cardResult.setVisibility(View.GONE);
            btnRetry.setVisibility(View.GONE);
            btnViewReport.setVisibility(View.GONE);
            tvStatus.setText("选择包含老师和你的视频");
            btnPickVideo.setVisibility(View.VISIBLE);
            if (coverImage != null) {
                coverImage.recycle();
                coverImage = null;
            }
            lastVideoUri = null;
        });
        btnViewReport.setOnClickListener(v -> {
            if (lastAnalysis != null && lastAnalysis.isSuccess()) {
                ReportActivity.setPendingAnalysis(lastAnalysis);
                ReportActivity.setCoverImage(coverImage);  // 传封面
                ReportActivity.setVideoUri(lastVideoUri);  // 传视频 URI
                startActivity(new Intent(this, ReportActivity.class));
            }
        });

        tvStatus.setText("选择一个包含老师示范和你跳舞的视频\n（例如：你在教室里跟老师一起跳的录像）");
    }

    private void pickVideo() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("video/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(Intent.createChooser(i, "选择师生同框视频"), PICK_VIDEO);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK_VIDEO && resultCode == RESULT_OK && data != null) {
            // 先进入框选界面让用户框选师生位置
            Intent roiIntent = new Intent(this, RoiSelectorActivity.class);
            roiIntent.putExtra(RoiSelectorActivity.EXTRA_VIDEO_URI, data.getData().toString());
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
        cardResult.setVisibility(View.GONE);
        btnRetry.setVisibility(View.GONE);
        progress.setVisibility(View.VISIBLE);
        tvStatus.setText("正在加载 AI 模型...");

        lastVideoUri = videoUri;  // 保存 URI，报告页用于播放

        executor.execute(() -> {
            try {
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

                DuoScoreResult result = new DuoScoreResult(
                        analysis.score, analysis.jointErrors, analysis.avgLagFrames,
                        analysis.validFrames, analysis.usedMirror, analysis.error);
                FeedbackGenerator.Feedback feedback = makeDuoFeedback(result);

                runOnUiThread(() -> showResult(result, feedback));

            } catch (Exception e) {
                runOnUiThread(() -> {
                    progress.setVisibility(View.GONE);
                    tvStatus.setText("分析失败：" + e.getMessage());
                    btnRetry.setVisibility(View.VISIBLE);
                });
            }
        });
    }

    private FeedbackGenerator.Feedback makeDuoFeedback(DuoScoreResult result) {
        // 临时包装成 ScoreResult 复用 FeedbackGenerator
        com.dancetime.app.score.ScoreResult wrapped =
                new com.dancetime.app.score.ScoreResult(
                        result.score, result.jointErrors,
                        result.validFrames, result.error);
        return FeedbackGenerator.generate(wrapped);
    }

    private void showResult(DuoScoreResult result, FeedbackGenerator.Feedback feedback) {
        progress.setVisibility(View.GONE);
        tvStatus.setText("");
        cardResult.setVisibility(View.VISIBLE);
        btnRetry.setVisibility(View.VISIBLE);
        btnViewReport.setVisibility(View.VISIBLE);

        tvScore.setText(String.format("%.0f", result.score));
        tvScore.setTextColor(result.score >= 85 ? 0xFF51CF66
                : result.score >= 70 ? 0xFF7E82F0
                : result.score >= 55 ? 0xFFFFA94D
                : result.score >= 40 ? 0xFFFF6B6B : 0xFF868E96);

        String grade = result.score >= 85 ? "A" : result.score >= 70 ? "B"
                : result.score >= 55 ? "C" : result.score >= 40 ? "D" : "E";
        String label = result.score >= 85 ? "动作准确" : result.score >= 70 ? "基本正确"
                : result.score >= 55 ? "有进步空间" : result.score >= 40 ? "需要加强" : "继续练习";
        tvGrade.setText(grade + " 级 · " + label);
        tvGrade.setTextColor(tvScore.getCurrentTextColor());

        tvSummary.setText(feedback.summary);
        tvLag.setText(result.getLagDescription());
        tvMirror.setText(result.getMirrorDescription());

        // 关节详情
        StringBuilder sb = new StringBuilder();
        if (!feedback.strengths.isEmpty()) {
            sb.append("✅ 做得好\n");
            for (FeedbackGenerator.Item item : feedback.strengths)
                sb.append("  ").append(item.text).append("\n");
            sb.append("\n");
        }
        if (!feedback.improvements.isEmpty()) {
            sb.append("⚠️ 需改进\n");
            for (FeedbackGenerator.Item item : feedback.improvements)
                sb.append("  ").append(item.text).append("\n");
        }
        tvDetails.setText(sb.toString().trim());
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
