package com.dancetime.app.ui;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.dancetime.app.R;
import com.google.android.material.button.MaterialButton;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 框选师生位置。
 *
 * 流程：
 *   1. 收到视频 URI
 *   2. 解码第一帧，显示在 DualRoiView 上
 *   3. 用户拖动红/蓝框调整师生位置
 *   4. 点「确认」→ 把视频 URI + 两个框坐标传给 DuoScoreActivity
 */
public class RoiSelectorActivity extends AppCompatActivity {

    public static final String EXTRA_VIDEO_URI     = "video_uri";
    public static final String EXTRA_VIDEO_WIDTH   = "video_w";
    public static final String EXTRA_VIDEO_HEIGHT  = "video_h";
    public static final String EXTRA_TEACHER_ROI   = "teacher_roi";   // int[4]: x,y,w,h
    public static final String EXTRA_STUDENT_ROI   = "student_roi";

    private DualRoiView roiView;
    private Uri videoUri;
    private int videoW, videoH;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_roi_selector);

        roiView = findViewById(R.id.roi_view);
        TextView tvHint = findViewById(R.id.tv_hint);
        MaterialButton btnConfirm = findViewById(R.id.btn_confirm);

        String uriStr = getIntent().getStringExtra(EXTRA_VIDEO_URI);
        if (uriStr == null) { finish(); return; }
        videoUri = Uri.parse(uriStr);

        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle("框选师生位置");
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        tvHint.setText("红框 = 老师  蓝框 = 学生\n长按框可拖动调整位置");

        // 后台解码第一帧
        executor.execute(() -> {
            Bitmap frame = extractFirstFrame(videoUri);
            if (frame != null) {
                runOnUiThread(() -> roiView.setFrameBitmap(frame));
            }
        });

        btnConfirm.setOnClickListener(v -> confirmSelection());
    }

    private Bitmap extractFirstFrame(Uri uri) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(this, uri);
            String wStr = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
            String hStr = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
            videoW = wStr != null ? Integer.parseInt(wStr) : 1280;
            videoH = hStr != null ? Integer.parseInt(hStr) : 720;
            return r.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
        } catch (Exception e) {
            return null;
        } finally {
            try { r.release(); } catch (Exception ignored) {}
        }
    }

    private void confirmSelection() {
        if (videoW == 0 || videoH == 0) {
            Toast.makeText(this, "视频尚未加载完成，请稍候", Toast.LENGTH_SHORT).show();
            return;
        }

        int[] teacherRoi = roiView.getTeacherRoiPx(videoW, videoH);
        int[] studentRoi = roiView.getStudentRoiPx(videoW, videoH);

        Intent result = new Intent();
        result.putExtra(EXTRA_VIDEO_URI, videoUri.toString());
        result.putExtra(EXTRA_VIDEO_WIDTH, videoW);
        result.putExtra(EXTRA_VIDEO_HEIGHT, videoH);
        result.putExtra(EXTRA_TEACHER_ROI, teacherRoi);
        result.putExtra(EXTRA_STUDENT_ROI, studentRoi);
        setResult(RESULT_OK, result);
        finish();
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
