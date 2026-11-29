package com.dancetime.app.ui;

import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.dancetime.app.R;
import com.dancetime.app.report.DanceReport;
import com.dancetime.app.report.DeepSeekClient;
import com.dancetime.app.report.FallbackReportGenerator;
import com.dancetime.app.score.DuoAnalysis;

/**
 * AI 分析报告页面。
 *
 * 收到 DuoAnalysis 后，调用 DeepSeek API 生成报告；
 * API 失败则降级用本地模板。
 */
public class ReportActivity extends AppCompatActivity {

    private static final String TAG = "ReportActivity";

    /**
     * 待分析的数据。
     *
     * 用静态字段而不是 Intent extra 传递：DuoAnalysis 里有嵌套的
     * List/Map 结构，实现 Serializable/Parcelable 要写一堆样板代码，
     * 而且 Intent 有 1MB 传输上限，帧数多时可能超限。
     * 调用方在 startActivity 之前调 setPendingAnalysis()。
     */
    private static DuoAnalysis pendingAnalysis;

    /**
     * 视频封面，用于让 AI 做视觉描述（衣着、姿态等）。
     * 和 pendingAnalysis 一样用静态字段传递，避免 Bitmap 走 Intent 超限。
     */
    private static android.graphics.Bitmap pendingCover;

    public static void setPendingAnalysis(DuoAnalysis analysis) {
        pendingAnalysis = analysis;
    }

    public static void setCoverImage(android.graphics.Bitmap cover) {
        pendingCover = cover;
    }

    /** 视频地址，用于点击时间戳跳转播放对应片段。 */
    private static android.net.Uri pendingVideoUri;

    public static void setVideoUri(android.net.Uri uri) {
        pendingVideoUri = uri;
    }

    private ProgressBar progressBar;
    private TextView tvLoading;
    private LinearLayout contentLayout;
    private TextView tvError;
    private android.net.Uri videoUri;  // 视频地址，用于时间戳跳转

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_report);

        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle("AI 分析报告");
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        progressBar = findViewById(R.id.progress_bar);
        tvLoading = findViewById(R.id.tv_loading);
        contentLayout = findViewById(R.id.content_layout);
        tvError = findViewById(R.id.tv_error);

        applyTheme();  // 应用保存的主题

        DuoAnalysis analysis = pendingAnalysis;
        android.graphics.Bitmap cover = pendingCover;
        videoUri = pendingVideoUri;
        pendingAnalysis = null;  // 取出后立刻清空，避免泄漏和串数据
        pendingCover = null;
        pendingVideoUri = null;
        if (analysis == null || !analysis.isSuccess()) {
            showError("没有可分析的数据，请重新评分");
            return;
        }

        generateReport(analysis, cover);
    }

    private void generateReport(DuoAnalysis analysis, android.graphics.Bitmap cover) {
        progressBar.setVisibility(View.VISIBLE);
        contentLayout.setVisibility(View.GONE);

        DeepSeekClient.generate(analysis, cover, new DeepSeekClient.Callback() {
            @Override
            public void onSuccess(DanceReport report) {
                progressBar.setVisibility(View.GONE);
                displayReport(report, analysis);
            }

            @Override
            public void onFailure(String error) {
                // 降级：用本地模板。记下原因，真机排查时能区分
                // "没配 Key"、"网络不通"、"API 报错" 这几种情况
                Log.w(TAG, "API 失败，降级本地模板。原因: " + error);
                DanceReport fallback = FallbackReportGenerator.generate(analysis);
                progressBar.setVisibility(View.GONE);
                displayReport(fallback, analysis);
            }
        });
    }

    private void displayReport(DanceReport report, DuoAnalysis analysis) {
        progressBar.setVisibility(View.GONE);
        tvLoading.setVisibility(View.GONE);
        contentLayout.setVisibility(View.VISIBLE);
        contentLayout.removeAllViews();

        // 分数卡片 - 渐变大卡片
        addScoreCard(analysis);

        // 综合评价
        addSectionTitle("综合评价");
        addTextCard(report.summary);

        // 核心改进点
        if (!report.keyPoints.isEmpty()) {
            addSectionTitle("核心改进点");
            for (int i = 0; i < report.keyPoints.size(); i++) {
                addBulletPoint((i + 1) + ". " + report.keyPoints.get(i));
            }
        }

        // 五维度雷达图
        if (!report.dimensionComments.isEmpty()) {
            addSectionTitle("五维度表现");
            addRadarChart(analysis.dimensions);
        }

        // 问题详情 - 编号 + 优先级标签
        if (!report.issues.isEmpty()) {
            addSectionTitle("这次先关注");
            for (int i = 0; i < report.issues.size(); i++) {
                addIssueCard(report.issues.get(i), i + 1, i == 0);  // 第一个标记为优先
            }
        }

        // 结尾寄语
        if (!report.closing.isEmpty()) {
            addSectionTitle("Kiri 老师说");
            addTextCard(report.closing);
        }

        // 降级标记
        if (report.isFallback) {
            addTextCard("（本地生成，联网后可获得更详细的分析）");
        }
    }

    private void addScoreCard(DuoAnalysis a) {
        com.google.android.material.card.MaterialCardView card = 
                new com.google.android.material.card.MaterialCardView(this);
        card.setCardElevation(dp(10));
        card.setRadius(dp(24));
        card.setUseCompatPadding(true);

        // 渐变背景（通过 GradientDrawable 实现）
        android.graphics.drawable.GradientDrawable gradient = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                new int[]{
                        getResources().getColor(R.color.accent_gradient_start),
                        getResources().getColor(R.color.accent_gradient_end)
                });
        gradient.setCornerRadius(dp(24));
        card.setBackground(gradient);

        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(dp(32), dp(32), dp(32), dp(32));

        TextView tvScore = new TextView(this);
        tvScore.setText(String.format("%.0f", a.score));
        tvScore.setTextSize(80);
        tvScore.setTextColor(0xFFFFFFFF);
        tvScore.setTypeface(null, android.graphics.Typeface.BOLD);
        tvScore.setGravity(android.view.Gravity.CENTER);
        tvScore.setShadowLayer(dp(20), 0, 0, 0x80FFFFFF);  // 发光效果

        TextView tvLabel = new TextView(this);
        tvLabel.setText("综合得分");
        tvLabel.setTextSize(16);
        tvLabel.setTextColor(0xE6FFFFFF);
        tvLabel.setGravity(android.view.Gravity.CENTER);

        TextView tvGrade = new TextView(this);
        tvGrade.setText(a.grade() + " 级 · " + a.gradeLabel());
        tvGrade.setTextSize(14);
        tvGrade.setTextColor(0xFFFFFFFF);
        tvGrade.setTypeface(null, android.graphics.Typeface.BOLD);
        tvGrade.setGravity(android.view.Gravity.CENTER);
        tvGrade.setPadding(dp(16), dp(8), dp(16), dp(8));
        tvGrade.setBackground(createRoundRectDrawable(0x4D000000, dp(20)));

        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        labelLp.gravity = android.view.Gravity.CENTER;
        labelLp.setMargins(0, dp(8), 0, dp(16));

        LinearLayout.LayoutParams gradeLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        gradeLp.gravity = android.view.Gravity.CENTER;

        inner.addView(tvScore);
        inner.addView(tvLabel, labelLp);
        inner.addView(tvGrade, gradeLp);
        card.addView(inner);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(24));
        contentLayout.addView(card, lp);
    }

    private void addSectionTitle(String title) {
        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextSize(20);
        tv.setTextColor(getResources().getColor(ThemeManager.getTextPrimary(this)));
        tv.setTypeface(null, android.graphics.Typeface.BOLD);
        tv.setPadding(dp(4), dp(20), dp(4), dp(10));
        contentLayout.addView(tv);
    }

    private void addTextCard(String text) {
        com.google.android.material.card.MaterialCardView card = 
                new com.google.android.material.card.MaterialCardView(this);
        styleCard(card, dp(16));

        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(15);
        tv.setTextColor(getResources().getColor(ThemeManager.getTextSecondary(this)));
        tv.setPadding(dp(18), dp(16), dp(18), dp(16));
        tv.setLineSpacing(dp(4), 1.0f);

        card.addView(tv);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(12));
        contentLayout.addView(card, lp);
    }

    /**
     * 统一卡片样式：深色用细边框分层，浅色用柔和阴影分层。
     * 这是两套主题的核心区别——深色背景上阴影看不见，只能靠边框；
     * 浅色背景上边框显得生硬，用阴影更柔和（方案 A 的做法）。
     */
    private void styleCard(com.google.android.material.card.MaterialCardView card, float radius) {
        card.setRadius(radius);
        card.setUseCompatPadding(true);
        card.setCardBackgroundColor(getResources().getColor(ThemeManager.getBgSecondary(this)));
        if (ThemeManager.isDarkTheme(this)) {
            card.setCardElevation(0);
            card.setStrokeWidth(dp(1));
            card.setStrokeColor(getResources().getColor(ThemeManager.getBorder(this)));
        } else {
            card.setCardElevation(dp(2));
            card.setStrokeWidth(0);
        }
    }

    private void addBulletPoint(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(16);
        tv.setTextColor(getResources().getColor(ThemeManager.getTextSecondary(this)));
        tv.setPadding(dp(32), dp(8), dp(16), dp(8));
        contentLayout.addView(tv);
    }

    private void addRadarChart(DuoAnalysis.Dimensions dims) {
        com.google.android.material.card.MaterialCardView card = 
                new com.google.android.material.card.MaterialCardView(this);
        styleCard(card, dp(20));

        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(dp(24), dp(24), dp(24), dp(24));

        TextView title = new TextView(this);
        title.setText("五维度表现");
        title.setTextSize(18);
        title.setTextColor(getResources().getColor(ThemeManager.getTextPrimary(this)));
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setAllCaps(true);
        title.setLetterSpacing(0.1f);

        RadarChartView radarChart = new RadarChartView(this);
        radarChart.setValues(
                (int) dims.framework,
                (int) dims.core,
                (int) dims.rhythm,
                (int) dims.power,
                (int) dims.coordination
        );
        radarChart.setDarkTheme(ThemeManager.isDarkTheme(this));

        LinearLayout.LayoutParams radarLp = new LinearLayout.LayoutParams(
                dp(240), dp(240));
        radarLp.gravity = android.view.Gravity.CENTER;
        radarLp.setMargins(0, dp(20), 0, 0);

        inner.addView(title);
        inner.addView(radarChart, radarLp);
        card.addView(inner);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(20));
        contentLayout.addView(card, lp);
    }

    private void addIssueCard(DanceReport.Issue issue, int number, boolean isPriority) {
        com.google.android.material.card.MaterialCardView card = 
                new com.google.android.material.card.MaterialCardView(this);
        styleCard(card, dp(16));

        // 优先级问题特殊处理
        if (isPriority) {
            if (ThemeManager.isDarkTheme(this)) {
                card.setStrokeColor(getResources().getColor(R.color.accent_pink));
            } else {
                card.setCardElevation(dp(4));
            }
        }

        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(dp(20), dp(20), dp(20), dp(20));
        inner.setPaddingRelative(dp(60), dp(20), dp(20), dp(20));  // 左侧留空给编号

        // 编号方块（左上角绝对定位）
        android.widget.FrameLayout container = new android.widget.FrameLayout(this);
        
        TextView tvNumber = new TextView(this);
        tvNumber.setText(String.format("%02d", number));
        tvNumber.setTextSize(18);
        tvNumber.setTextColor(ThemeManager.isDarkTheme(this) ? 0xFF1A1F3A : 0xFFFFFFFF);
        tvNumber.setTypeface(null, android.graphics.Typeface.BOLD);
        tvNumber.setGravity(android.view.Gravity.CENTER);
        tvNumber.setBackground(createGradientDrawable(
                getResources().getColor(R.color.accent_cyan),
                getResources().getColor(R.color.accent_blue),
                dp(10)
        ));
        android.widget.FrameLayout.LayoutParams numLp = new android.widget.FrameLayout.LayoutParams(dp(36), dp(36));
        numLp.leftMargin = dp(20);
        numLp.topMargin = dp(20);
        container.addView(tvNumber, numLp);

        // 优先级标签
        if (isPriority) {
            TextView badge = new TextView(this);
            badge.setText("优先改善");
            badge.setTextSize(11);
            badge.setTextColor(0xFFFFFFFF);
            badge.setTypeface(null, android.graphics.Typeface.BOLD);
            badge.setAllCaps(true);
            badge.setLetterSpacing(0.05f);
            badge.setPadding(dp(10), dp(4), dp(10), dp(4));
            badge.setBackground(createGradientDrawable(
                    getResources().getColor(R.color.accent_pink),
                    getResources().getColor(R.color.accent_red),
                    dp(12)
            ));
            LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            badgeLp.setMargins(0, 0, 0, dp(8));
            inner.addView(badge, badgeLp);
        }

        // 标题
        TextView tvTitle = new TextView(this);
        tvTitle.setText(issue.title);
        tvTitle.setTextSize(16);
        tvTitle.setTextColor(getResources().getColor(ThemeManager.getTextPrimary(this)));
        tvTitle.setTypeface(null, android.graphics.Typeface.BOLD);

        inner.addView(tvTitle);

        // 时间标签
        if (!issue.timeRange.isEmpty()) {
            TextView tvTime = new TextView(this);
            tvTime.setText(issue.timeRange);
            tvTime.setTextSize(12);
            tvTime.setTextColor(getResources().getColor(ThemeManager.getTimeText(this)));
            tvTime.setTypeface(null, android.graphics.Typeface.BOLD);
            tvTime.setPadding(dp(10), dp(4), dp(10), dp(4));
            tvTime.setBackground(createRoundRectDrawable(
                    getResources().getColor(ThemeManager.getTimeBg(this)), dp(12)));
            
            LinearLayout.LayoutParams timeLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            timeLp.setMargins(0, dp(8), 0, dp(12));
            inner.addView(tvTime, timeLp);
        }

        // 问题描述
        if (!issue.problem.isEmpty()) {
            TextView tvDesc = new TextView(this);
            tvDesc.setText(issue.problem);
            tvDesc.setTextSize(14);
            tvDesc.setTextColor(getResources().getColor(ThemeManager.getTextSecondary(this)));
            tvDesc.setLineSpacing(dp(4), 1.0f);
            LinearLayout.LayoutParams descLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            descLp.setMargins(0, 0, 0, dp(12));
            inner.addView(tvDesc, descLp);
        }

        // 练习建议
        if (!issue.practice.isEmpty()) {
            TextView tvPractice = new TextView(this);
            tvPractice.setText("💡 " + issue.practice);
            tvPractice.setTextSize(14);
            tvPractice.setTextColor(getResources().getColor(ThemeManager.getTextSecondary(this)));
            tvPractice.setLineSpacing(dp(4), 1.0f);
            tvPractice.setPadding(dp(12), dp(12), dp(12), dp(12));
            tvPractice.setBackground(createLeftBorderDrawable(
                    getResources().getColor(ThemeManager.getPracticeBg(this)),
                    getResources().getColor(R.color.accent_gradient_start),
                    dp(8), dp(3)
            ));
            LinearLayout.LayoutParams pracLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            pracLp.setMargins(0, 0, 0, dp(12));
            inner.addView(tvPractice, pracLp);
        }

        // 播放按钮 - 渐变样式
        if (!issue.timeRange.isEmpty() && videoUri != null) {
            com.google.android.material.button.MaterialButton btnPlay =
                    new com.google.android.material.button.MaterialButton(this);
            btnPlay.setText("▶ 播放片段");
            btnPlay.setTextSize(14);
            btnPlay.setTextColor(0xFFFFFFFF);
            btnPlay.setAllCaps(false);
            btnPlay.setTypeface(null, android.graphics.Typeface.BOLD);
            btnPlay.setBackground(createGradientDrawable(
                    getResources().getColor(R.color.accent_gradient_start),
                    getResources().getColor(R.color.accent_gradient_end),
                    dp(20)
            ));
            btnPlay.setPadding(dp(18), dp(10), dp(18), dp(10));
            
            LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            
            float timeSec = parseTimeFromRange(issue.timeRange);
            btnPlay.setOnClickListener(v -> playVideoAt(timeSec));
            
            inner.addView(btnPlay, btnLp);
        }

        container.addView(inner);
        card.addView(container);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(16));
        contentLayout.addView(card, lp);
    }

    /** 从"约第 X 秒"或"约第 X.Y 秒"中提取数字 */
    private float parseTimeFromRange(String timeRange) {
        try {
            // 匹配"第 1.2 秒"、"第 3 秒"等格式
            java.util.regex.Pattern p = java.util.regex.Pattern.compile("([0-9.]+)\\s*秒");
            java.util.regex.Matcher m = p.matcher(timeRange);
            if (m.find()) {
                return Float.parseFloat(m.group(1));
            }
        } catch (Exception ignored) {}
        return 0f;
    }

    /**
     * 在弹窗里播放视频的指定片段。
     *
     * 为什么不跳外部播放器：ACTION_VIEW 的 "position" extra 不是标准约定，
     * 各家播放器支持不一，多数会忽略它从头播。
     *
     * 为什么要自己控制结束时间：VideoView 只有 seekTo 没有"播到某处停"，
     * 光设起点会一路播到片尾。这里用 Handler 在终点主动 pause。
     *
     * 片段范围：目标时刻前 1 秒 → 后 2 秒，共 3 秒。
     * 往前给的是动作入场，往后给的是问题之后的收尾，两边都留才看得懂发生了什么。
     */
    private void playVideoAt(float timeSec) {
        if (videoUri == null) {
            android.widget.Toast.makeText(this, "视频地址丢失，请重新分析", 
                    android.widget.Toast.LENGTH_SHORT).show();
            return;
        }

        final int startMs = Math.max(0, (int) ((timeSec - 1f) * 1000));
        final int clipDurationMs = 3000;   // 片段总长
        final int endMs = startMs + clipDurationMs;

        android.widget.VideoView videoView = new android.widget.VideoView(this);
        android.widget.FrameLayout container = new android.widget.FrameLayout(this);
        container.setBackgroundColor(0xFF000000);
        container.addView(videoView, new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                dp(240)));

        final android.os.Handler handler = new android.os.Handler(
                android.os.Looper.getMainLooper());
        final Runnable stopAtEnd = () -> {
            if (videoView.isPlaying()) videoView.pause();
        };

        android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(this)
                .setTitle(String.format(java.util.Locale.US,
                        "第 %.1f 秒 · 播放 3 秒片段", timeSec))
                .setView(container)
                .setPositiveButton("关闭", (d, w) -> {
                    handler.removeCallbacks(stopAtEnd);
                    videoView.stopPlayback();
                    d.dismiss();
                })
                .setOnDismissListener(d -> {
                    handler.removeCallbacks(stopAtEnd);
                    videoView.stopPlayback();
                })
                .create();

        videoView.setOnPreparedListener(mp -> {
            mp.setLooping(false);
            videoView.seekTo(startMs);
            // seekTo 之后要等一小会儿才能真正到位，立刻 start 有概率从头播
            videoView.postDelayed(() -> {
                videoView.start();
                // 播放时长 = 片段长度；到点暂停，就只放到片段结尾
                handler.postDelayed(stopAtEnd, clipDurationMs);
            }, 150);
        });

        videoView.setOnErrorListener((mp, what, extra) -> {
            Log.w(TAG, "视频播放失败 what=" + what + " extra=" + extra);
            handler.removeCallbacks(stopAtEnd);
            String reason = (what == 1 && extra == -1101)
                    ? "视频编码格式不支持，建议转成 H.264 的 MP4"
                    : "播放失败（错误码 " + what + "/" + extra + "）";
            android.widget.Toast.makeText(this, reason,
                    android.widget.Toast.LENGTH_LONG).show();
            dialog.dismiss();
            return true;
        });

        videoView.setVideoURI(videoUri);
        dialog.show();
    }

    private int scoreColor(int score) {
        if (score >= 80) return 0xFF51CF66;
        if (score >= 60) return 0xFF7E82F0;
        return 0xFFFFA94D;
    }

    private void showError(String msg) {
        progressBar.setVisibility(View.GONE);
        contentLayout.setVisibility(View.GONE);
        tvError.setVisibility(View.VISIBLE);
        tvError.setText(msg);
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }

    @Override
    public boolean onCreateOptionsMenu(android.view.Menu menu) {
        getMenuInflater().inflate(R.menu.menu_report, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(android.view.MenuItem item) {
        if (item.getItemId() == R.id.action_toggle_theme) {
            ThemeManager.toggleTheme(this);
            recreate();  // 重建 Activity 以应用新主题
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void applyTheme() {
        // 应用主题到根布局
        View root = findViewById(R.id.root_layout);
        if (root != null) {
            root.setBackgroundColor(getResources().getColor(ThemeManager.getBgPrimary(this)));
        }
    }

    // ===== 辅助方法 =====

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }

    /** 创建渐变背景（左上到右下）*/
    private android.graphics.drawable.GradientDrawable createGradientDrawable(
            int startColor, int endColor, float cornerRadius) {
        android.graphics.drawable.GradientDrawable gradient = 
                new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                        new int[]{startColor, endColor});
        gradient.setCornerRadius(cornerRadius);
        return gradient;
    }

    /** 创建圆角纯色背景 */
    private android.graphics.drawable.GradientDrawable createRoundRectDrawable(
            int color, float cornerRadius) {
        android.graphics.drawable.GradientDrawable drawable = 
                new android.graphics.drawable.GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(cornerRadius);
        return drawable;
    }

    /** 创建左侧带色条的背景（用于练习建议）*/
    private android.graphics.drawable.LayerDrawable createLeftBorderDrawable(
            int bgColor, int borderColor, float cornerRadius, float borderWidth) {
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(cornerRadius);

        android.graphics.drawable.GradientDrawable border = new android.graphics.drawable.GradientDrawable();
        border.setColor(borderColor);
        border.setCornerRadii(new float[]{cornerRadius, cornerRadius, 0, 0, 0, 0, cornerRadius, cornerRadius});

        android.graphics.drawable.LayerDrawable layer = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{bg, border});
        layer.setLayerInset(1, 0, 0, (int)(getResources().getDisplayMetrics().density * 1000), 0);
        layer.setLayerWidth(1, (int) borderWidth);
        return layer;
    }
}


