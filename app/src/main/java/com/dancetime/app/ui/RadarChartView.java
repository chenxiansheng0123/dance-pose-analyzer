package com.dancetime.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;

/**
 * 五维度雷达图。
 *
 * 为什么用雷达图而不是进度条：
 *   五个维度画成多边形后，形状本身就说明问题——
 *   哪边凹进去就是哪边弱，不用逐条读数字对比。
 *   进度条要一行行看完才知道哪项最差。
 *
 * 绘制层次（从下到上）：
 *   1. 三层背景网格（25% / 50% / 100%）
 *   2. 五条从中心到顶点的轴线
 *   3. 数据多边形（半透明填充 + 描边）
 *   4. 顶点圆点
 *   5. 外侧标签和数值
 */
public class RadarChartView extends View {

    private static final int AXIS_COUNT = 5;
    private static final String[] LABELS = {"框架", "核心", "节奏", "力量", "协调"};

    /** 各维度得分 0-100，顺序和 LABELS 对应。 */
    private final float[] values = new float[AXIS_COUNT];

    private final Paint gridPaint   = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint axisPaint   = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint   = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint    = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint  = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint valuePaint  = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Path path = new Path();

    private boolean darkTheme = true;

    public RadarChartView(Context context) {
        super(context);
        init();
    }

    public RadarChartView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        gridPaint.setStyle(Paint.Style.STROKE);
        gridPaint.setStrokeWidth(dp(1));

        axisPaint.setStyle(Paint.Style.STROKE);
        axisPaint.setStrokeWidth(dp(1));

        fillPaint.setStyle(Paint.Style.FILL);

        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(dp(2));
        strokePaint.setStrokeJoin(Paint.Join.ROUND);

        dotPaint.setStyle(Paint.Style.FILL);

        labelPaint.setTextSize(sp(12));
        labelPaint.setFakeBoldText(true);

        valuePaint.setTextSize(sp(13));
        valuePaint.setFakeBoldText(true);

        applyTheme();
    }

    /** 设置五个维度的分数（0-100）。 */
    public void setValues(int framework, int core, int rhythm, int power, int coordination) {
        values[0] = clamp(framework);
        values[1] = clamp(core);
        values[2] = clamp(rhythm);
        values[3] = clamp(power);
        values[4] = clamp(coordination);
        invalidate();
    }

    public void setDarkTheme(boolean dark) {
        this.darkTheme = dark;
        applyTheme();
        invalidate();
    }

    private void applyTheme() {
        if (darkTheme) {
            gridPaint.setColor(Color.parseColor("#2D3454"));
            axisPaint.setColor(Color.parseColor("#2D3454"));
            fillPaint.setColor(Color.parseColor("#4D667EEA"));   // 30% 透明度
            strokePaint.setColor(Color.parseColor("#667EEA"));
            dotPaint.setColor(Color.parseColor("#00F2FE"));
            labelPaint.setColor(Color.parseColor("#8B92B0"));
            valuePaint.setColor(Color.parseColor("#00F2FE"));
        } else {
            gridPaint.setColor(Color.parseColor("#E2E8F0"));
            axisPaint.setColor(Color.parseColor("#E2E8F0"));
            fillPaint.setColor(Color.parseColor("#26667EEA"));   // 15% 透明度，白底上不能太重
            strokePaint.setColor(Color.parseColor("#667EEA"));
            dotPaint.setColor(Color.parseColor("#667EEA"));
            labelPaint.setColor(Color.parseColor("#718096"));
            valuePaint.setColor(Color.parseColor("#667EEA"));
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        // 正方形，宽度优先
        int w = MeasureSpec.getSize(widthMeasureSpec);
        setMeasuredDimension(w, w);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;

        float cx = w / 2f, cy = h / 2f;
        // 留出外圈空间给标签和数值，否则会被裁掉
        float radius = Math.min(w, h) / 2f - dp(32);

        drawGrid(canvas, cx, cy, radius);
        drawAxes(canvas, cx, cy, radius);
        drawData(canvas, cx, cy, radius);
        drawLabels(canvas, cx, cy, radius);
    }

    /** 三层同心多边形网格。 */
    private void drawGrid(Canvas canvas, float cx, float cy, float radius) {
        float[] levels = {0.25f, 0.5f, 1.0f};
        for (float level : levels) {
            path.reset();
            for (int i = 0; i < AXIS_COUNT; i++) {
                float angle = angleOf(i);
                float x = cx + (float) Math.cos(angle) * radius * level;
                float y = cy + (float) Math.sin(angle) * radius * level;
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            path.close();
            canvas.drawPath(path, gridPaint);
        }
    }

    /** 从中心到各顶点的轴线。 */
    private void drawAxes(Canvas canvas, float cx, float cy, float radius) {
        for (int i = 0; i < AXIS_COUNT; i++) {
            float angle = angleOf(i);
            canvas.drawLine(cx, cy,
                    cx + (float) Math.cos(angle) * radius,
                    cy + (float) Math.sin(angle) * radius,
                    axisPaint);
        }
    }

    /** 数据多边形 + 顶点圆点。 */
    private void drawData(Canvas canvas, float cx, float cy, float radius) {
        path.reset();
        float[] px = new float[AXIS_COUNT];
        float[] py = new float[AXIS_COUNT];

        for (int i = 0; i < AXIS_COUNT; i++) {
            float angle = angleOf(i);
            float ratio = values[i] / 100f;
            px[i] = cx + (float) Math.cos(angle) * radius * ratio;
            py[i] = cy + (float) Math.sin(angle) * radius * ratio;
            if (i == 0) path.moveTo(px[i], py[i]); else path.lineTo(px[i], py[i]);
        }
        path.close();

        canvas.drawPath(path, fillPaint);
        canvas.drawPath(path, strokePaint);

        for (int i = 0; i < AXIS_COUNT; i++) {
            canvas.drawCircle(px[i], py[i], dp(4), dotPaint);
        }
    }

    /** 外侧标签和数值。 */
    private void drawLabels(Canvas canvas, float cx, float cy, float radius) {
        float labelRadius = radius + dp(20);

        for (int i = 0; i < AXIS_COUNT; i++) {
            float angle = angleOf(i);
            float x = cx + (float) Math.cos(angle) * labelRadius;
            float y = cy + (float) Math.sin(angle) * labelRadius;

            // 根据顶点在圆周上的方位决定文字对齐，避免压线
            Paint.Align align;
            float cos = (float) Math.cos(angle);
            if (cos > 0.3f)       align = Paint.Align.LEFT;
            else if (cos < -0.3f) align = Paint.Align.RIGHT;
            else                  align = Paint.Align.CENTER;

            labelPaint.setTextAlign(align);
            valuePaint.setTextAlign(align);

            canvas.drawText(LABELS[i], x, y, labelPaint);
            canvas.drawText(String.valueOf((int) values[i]), x, y + sp(15), valuePaint);
        }
    }

    /** 第 i 个顶点的角度。-90° 让第一个顶点朝正上方。 */
    private float angleOf(int i) {
        return (float) (-Math.PI / 2 + 2 * Math.PI * i / AXIS_COUNT);
    }

    private float clamp(int v) {
        return Math.max(0, Math.min(100, v));
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private float sp(float value) {
        return value * getResources().getDisplayMetrics().scaledDensity;
    }
}
