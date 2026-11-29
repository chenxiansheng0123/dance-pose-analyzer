package com.dancetime.app.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.dancetime.app.R;
import com.dancetime.app.pose.PoseExtractor;
import com.dancetime.app.pose.PoseFrame;
import com.dancetime.app.score.DanceScorer;
import com.dancetime.app.score.FeedbackGenerator;
import com.dancetime.app.score.ScoreResult;
import com.dancetime.app.store.ActionStore;
import com.google.android.material.button.MaterialButton;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 评分流程：
 * 1. 从 Intent 拿到 action_id
 * 2. 用户选视频
 * 3. 后台：加载标准动作 → 提取用户帧 → DTW 评分 → 展示结果
 */
public class ScoreActivity extends AppCompatActivity {

    private static final int PICK_VIDEO = 3001;

    private String actionId, actionName;
    private TextView tvTitle, tvStatus, tvScore, tvGrade, tvSummary, tvDetails;
    private View cardResult;
    private ProgressBar progress;
    private MaterialButton btnPickVideo, btnRetry;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_score);

        actionId   = getIntent().getStringExtra("action_id");
        actionName = getIntent().getStringExtra("action_name");

        tvTitle    = findViewById(R.id.tv_title);
        tvStatus   = findViewById(R.id.tv_status);
        tvScore    = findViewById(R.id.tv_score);
        tvGrade    = findViewById(R.id.tv_grade);
        tvSummary  = findViewById(R.id.tv_summary);
        tvDetails  = findViewById(R.id.tv_details);
        cardResult = findViewById(R.id.card_result);
        progress   = findViewById(R.id.progress);
        btnPickVideo = findViewById(R.id.btn_pick_video);
        btnRetry   = findViewById(R.id.btn_retry);

        tvTitle.setText("对比动作：" + actionName);
        cardResult.setVisibility(View.GONE);
        btnRetry.setVisibility(View.GONE);
        btnPickVideo.setOnClickListener(v -> pickVideo());
        btnRetry.setOnClickListener(v -> {
            cardResult.setVisibility(View.GONE);
            btnRetry.setVisibility(View.GONE);
            tvStatus.setText("选择你的舞蹈视频，和「" + actionName + "」对比评分");
            btnPickVideo.setVisibility(View.VISIBLE);
        });

        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle("AI 评分");
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        tvStatus.setText("选择你的舞蹈视频，和「" + actionName + "」对比评分");
    }

    private void pickVideo() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("video/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(Intent.createChooser(i, "选择你的舞蹈视频"), PICK_VIDEO);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == PICK_VIDEO && res == RESULT_OK && data != null) {
            runScoring(data.getData());
        }
    }

    private void runScoring(Uri userVideoUri) {
        btnPickVideo.setVisibility(View.GONE);
        cardResult.setVisibility(View.GONE);
        btnRetry.setVisibility(View.GONE);
        progress.setVisibility(View.VISIBLE);
        tvStatus.setText("正在加载 AI 模型...");

        executor.execute(() -> {
            try {
                // 1. 加载标准动作帧
                runOnUiThread(() -> tvStatus.setText("加载标准动作..."));
                ActionStore store = new ActionStore(this);
                List<PoseFrame> stdFrames = store.loadFrames(actionId);
                long sampleMs = 500L; // 默认值，实际应从 meta 读
                // 读取 meta 里的 sampleMs
                for (var m : store.listAll()) {
                    if (m.id.equals(actionId)) { sampleMs = m.sampleMs; break; }
                }

                // 2. 提取用户视频帧
                runOnUiThread(() -> tvStatus.setText("识别你的姿态关键点..."));
                PoseExtractor extractor = new PoseExtractor(this);
                List<PoseFrame> userFrames = extractor.extract(this, userVideoUri, sampleMs);
                extractor.close();

                // 3. 评分
                runOnUiThread(() -> tvStatus.setText("计算评分..."));
                ScoreResult result = DanceScorer.score(userFrames, stdFrames);
                FeedbackGenerator.Feedback feedback = FeedbackGenerator.generate(result);

                // 4. 展示结果
                runOnUiThread(() -> showResult(result, feedback));

            } catch (Exception e) {
                runOnUiThread(() -> {
                    progress.setVisibility(View.GONE);
                    tvStatus.setText("分析失败：" + e.getMessage());
                    btnRetry.setVisibility(View.VISIBLE);
                    Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void showResult(ScoreResult result, FeedbackGenerator.Feedback feedback) {
        progress.setVisibility(View.GONE);
        tvStatus.setText("");
        cardResult.setVisibility(View.VISIBLE);
        btnRetry.setVisibility(View.VISIBLE);

        // 分数
        tvScore.setText(String.format("%.0f", result.score));
        tvScore.setTextColor(result.gradeColor());

        // 等级
        tvGrade.setText(result.grade() + " 级 · " + result.gradeLabel());
        tvGrade.setTextColor(result.gradeColor());

        // 总结
        tvSummary.setText(feedback.summary);

        // 详情
        StringBuilder sb = new StringBuilder();
        if (!feedback.strengths.isEmpty()) {
            sb.append("✅ 做得好\n");
            for (FeedbackGenerator.Item item : feedback.strengths) {
                sb.append("  ").append(item.text).append("\n");
            }
            sb.append("\n");
        }
        if (!feedback.improvements.isEmpty()) {
            sb.append("⚠️ 需改进\n");
            for (FeedbackGenerator.Item item : feedback.improvements) {
                sb.append("  ").append(item.text).append("\n");
            }
        }
        tvDetails.setText(sb.toString().trim());
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdown();
    }
}
