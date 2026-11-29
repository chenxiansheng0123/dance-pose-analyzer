package com.dancetime.app.ui;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.dancetime.app.R;
import com.dancetime.app.pose.PoseExtractor;
import com.dancetime.app.pose.PoseFrame;
import com.dancetime.app.store.ActionMeta;
import com.dancetime.app.store.ActionStore;
import com.google.android.material.button.MaterialButton;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class CreateActionActivity extends AppCompatActivity {

    private static final int PICK_VIDEO = 2001;
    private static final long SAMPLE_MS = 500L;

    private EditText editName;
    private MaterialButton btnPickVideo, btnCreate;
    private TextView tvStatus, tvVideoInfo;
    private ProgressBar progress;

    private Uri videoUri;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_create_action);

        editName    = findViewById(R.id.edit_action_name);
        btnPickVideo= findViewById(R.id.btn_pick_video);
        btnCreate   = findViewById(R.id.btn_create);
        tvStatus    = findViewById(R.id.tv_status);
        tvVideoInfo = findViewById(R.id.tv_video_info);
        progress    = findViewById(R.id.progress);

        btnPickVideo.setOnClickListener(v -> pickVideo());
        btnCreate.setOnClickListener(v -> createAction());
        
        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle("创建标准动作");
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }
    }

    private void pickVideo() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("video/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(Intent.createChooser(i, "选择示范视频"), PICK_VIDEO);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == PICK_VIDEO && res == RESULT_OK && data != null) {
            videoUri = data.getData();
            tvVideoInfo.setVisibility(View.VISIBLE);
            tvVideoInfo.setText("已选择视频：" + videoUri.getLastPathSegment());
            updateCreateBtn();
        }
    }

    private void updateCreateBtn() {
        boolean ready = videoUri != null
                && editName.getText().toString().trim().length() > 0;
        btnCreate.setEnabled(ready);
    }

    private void createAction() {
        String name = editName.getText().toString().trim();
        if (name.isEmpty()) {
            Toast.makeText(this, "请输入动作名称", Toast.LENGTH_SHORT).show();
            return;
        }
        if (videoUri == null) {
            Toast.makeText(this, "请选择示范视频", Toast.LENGTH_SHORT).show();
            return;
        }

        setUiEnabled(false);
        progress.setVisibility(View.VISIBLE);
        tvStatus.setText("正在加载 AI 模型...");

        final Uri uri = videoUri;
        final String actionName = name;

        executor.execute(() -> {
            try {
                runOnUiThread(() -> tvStatus.setText("正在提取姿态关键点..."));

                PoseExtractor extractor = new PoseExtractor(this);
                List<PoseFrame> frames = extractor.extract(this, uri, SAMPLE_MS);
                extractor.close();

                float detectionRate = computeDetectionRate(uri, frames.size());

                // 质量把关：识别率太低不允许作为标准动作
                if (detectionRate < 0.8f) {
                    int pct = Math.round(detectionRate * 100);
                    throw new Exception("视频识别率过低（" + pct + "%，要求 ≥80%）。"
                            + "\n请确保：全身在画面内、光线充足、单人出镜。");
                }

                long durationMs = getDuration(uri);
                ActionMeta meta = new ActionMeta(
                        UUID.randomUUID().toString().replace("-", "").substring(0, 12),
                        actionName, frames.size(), SAMPLE_MS,
                        detectionRate, durationMs);

                ActionStore store = new ActionStore(this);
                store.save(meta, frames);

                runOnUiThread(() -> {
                    Toast.makeText(this,
                            "创建成功：" + actionName + " (" + frames.size() + " 帧)",
                            Toast.LENGTH_SHORT).show();
                    setResult(RESULT_OK);
                    finish();
                });

            } catch (Exception e) {
                runOnUiThread(() -> {
                    setUiEnabled(true);
                    progress.setVisibility(View.GONE);
                    tvStatus.setText("失败：" + e.getMessage());
                    Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private float computeDetectionRate(Uri uri, int detected) {
        // 估算采样帧数
        long duration = getDuration(uri);
        if (duration <= 0) return 1f;
        int estimated = Math.max(1, (int)(duration / SAMPLE_MS));
        return Math.min(1f, (float) detected / estimated);
    }

    private long getDuration(Uri uri) {
        android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
        try {
            r.setDataSource(this, uri);
            String d = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION);
            return d != null ? Long.parseLong(d) : 0L;
        } catch (Exception e) {
            return 0L;
        } finally {
            try { r.release(); } catch (Exception ignored) {}
        }
    }

    private void setUiEnabled(boolean enabled) {
        editName.setEnabled(enabled);
        btnPickVideo.setEnabled(enabled);
        btnCreate.setEnabled(enabled);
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
