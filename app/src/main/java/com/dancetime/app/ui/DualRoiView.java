package com.dancetime.app.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

/**
 * 双人框选视图 —— 支持拖动移动 + 8 个控制点调整大小。
 *
 * 每个框有 8 个控制点（四角 + 四边中点），触摸控制点可调整大小，
 * 触摸框内部（非控制点区域）可整体移动框。
 *
 * 坐标全部用归一化坐标（0-1 相对控件尺寸）存储，
 * 只在 onDraw 和最终输出时换算成像素。
 */
public class DualRoiView extends View {

    // 老师框（红色）和学生框（蓝色）初始位置
    private final RectF teacherRect = new RectF(0.02f, 0.05f, 0.48f, 0.95f);
    private final RectF studentRect = new RectF(0.52f, 0.05f, 0.98f, 0.95f);

    // 控制点索引（8 个）
    // 0=左上  1=上中  2=右上
    // 3=左中          4=右中
    // 5=左下  6=下中  7=右下
    private static final int HANDLE_COUNT = 8;
    private static final float HANDLE_RADIUS_NORM = 0.025f; // 控制点半径（归一化）
    private static final float MIN_BOX_SIZE = 0.08f;        // 最小框尺寸（归一化）

    // 拖动状态
    private static final int NONE     = 0;
    private static final int MOVE_T   = 1;  // 移动老师框
    private static final int MOVE_S   = 2;  // 移动学生框
    private static final int RESIZE_T = 3;  // 调整老师框大小
    private static final int RESIZE_S = 4;  // 调整学生框大小

    private int dragMode  = NONE;
    private int handleIdx = -1;
    private float lastNx, lastNy;

    // 画笔
    private final Paint teacherStroke = new Paint();
    private final Paint studentStroke = new Paint();
    private final Paint teacherFill   = new Paint();
    private final Paint studentFill   = new Paint();
    private final Paint handlePaint   = new Paint();
    private final Paint labelPaint    = new Paint();

    private Bitmap frameBitmap;

    public DualRoiView(Context context) { super(context); init(); }
    public DualRoiView(Context context, AttributeSet attrs) { super(context, attrs); init(); }

    private void init() {
        teacherStroke.setStyle(Paint.Style.STROKE);
        teacherStroke.setColor(Color.RED);
        teacherStroke.setStrokeWidth(5f);
        teacherStroke.setAntiAlias(true);

        studentStroke.setStyle(Paint.Style.STROKE);
        studentStroke.setColor(Color.parseColor("#2196F3"));
        studentStroke.setStrokeWidth(5f);
        studentStroke.setAntiAlias(true);

        teacherFill.setStyle(Paint.Style.FILL);
        teacherFill.setColor(Color.parseColor("#33FF0000"));

        studentFill.setStyle(Paint.Style.FILL);
        studentFill.setColor(Color.parseColor("#332196F3"));

        handlePaint.setAntiAlias(true);

        labelPaint.setTextSize(40f);
        labelPaint.setAntiAlias(true);
        labelPaint.setFakeBoldText(true);
    }

    public void setFrameBitmap(Bitmap bitmap) {
        this.frameBitmap = bitmap;
        invalidate();
    }

    // ── 绘制 ─────────────────────────────────────────────────

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;

        // 背景帧：按原视频宽高比居中显示，不拉伸变形
        if (frameBitmap != null && !frameBitmap.isRecycled()) {
            int bw = frameBitmap.getWidth();
            int bh = frameBitmap.getHeight();
            float videoAspect = (float) bw / bh;
            float viewAspect = (float) w / h;

            android.graphics.Rect dst;
            if (videoAspect > viewAspect) {
                // 视频更宽，左右填满，上下留黑边
                int drawH = (int) (w / videoAspect);
                int offsetY = (h - drawH) / 2;
                dst = new android.graphics.Rect(0, offsetY, w, offsetY + drawH);
            } else {
                // 视频更高（或正方形），上下填满，左右留黑边
                int drawW = (int) (h * videoAspect);
                int offsetX = (w - drawW) / 2;
                dst = new android.graphics.Rect(offsetX, 0, offsetX + drawW, h);
            }
            canvas.drawColor(Color.BLACK);  // 黑边底色
            canvas.drawBitmap(frameBitmap, null, dst, null);
        } else {
            canvas.drawColor(Color.BLACK);
        }

        drawBox(canvas, teacherRect, teacherFill, teacherStroke,
                Color.RED, "👨‍🏫 老师", w, h);
        drawBox(canvas, studentRect, studentFill, studentStroke,
                Color.parseColor("#2196F3"), "🧑 我", w, h);
    }

    private void drawBox(Canvas canvas, RectF norm, Paint fill, Paint stroke,
                          int color, String label, int w, int h) {
        RectF px = toPx(norm, w, h);

        // 半透明填充
        canvas.drawRect(px, fill);
        // 边框
        canvas.drawRect(px, stroke);

        // 标签（左上角）
        labelPaint.setColor(color);
        canvas.drawText(label, px.left + 10, px.top + 44, labelPaint);

        // 8 个控制点
        float[] cx = handleCx(px);
        float[] cy = handleCy(px);
        float hr = HANDLE_RADIUS_NORM * Math.min(w, h);
        for (int i = 0; i < HANDLE_COUNT; i++) {
            // 白色填充
            handlePaint.setStyle(Paint.Style.FILL);
            handlePaint.setColor(Color.WHITE);
            canvas.drawCircle(cx[i], cy[i], hr, handlePaint);
            // 彩色边框
            handlePaint.setStyle(Paint.Style.STROKE);
            handlePaint.setStrokeWidth(3f);
            handlePaint.setColor(color);
            canvas.drawCircle(cx[i], cy[i], hr, handlePaint);
        }
    }

    // ── 控制点坐标（像素） ───────────────────────────────────

    private float[] handleCx(RectF px) {
        float l = px.left, r = px.right, mx = (l + r) / 2;
        return new float[]{l, mx, r, l, r, l, mx, r};
    }

    private float[] handleCy(RectF px) {
        float t = px.top, b = px.bottom, my = (t + b) / 2;
        return new float[]{t, t, t, my, my, b, b, b};
    }

    // ── 触摸事件 ─────────────────────────────────────────────

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return false;

        float nx = event.getX() / w;
        float ny = event.getY() / h;

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                lastNx = nx; lastNy = ny;
                float hr = HANDLE_RADIUS_NORM * 1.8f; // 触摸热区放大

                // 先检测控制点（优先级高于移动）
                int th = nearestHandle(nx, ny, teacherRect, w, h, hr);
                int sh = nearestHandle(nx, ny, studentRect, w, h, hr);
                if (th >= 0) {
                    dragMode = RESIZE_T; handleIdx = th;
                } else if (sh >= 0) {
                    dragMode = RESIZE_S; handleIdx = sh;
                } else if (teacherRect.contains(nx, ny)) {
                    dragMode = MOVE_T;
                } else if (studentRect.contains(nx, ny)) {
                    dragMode = MOVE_S;
                }
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (dragMode == NONE) break;
                float dx = nx - lastNx, dy = ny - lastNy;
                switch (dragMode) {
                    case MOVE_T:   moveBox(teacherRect, dx, dy); break;
                    case MOVE_S:   moveBox(studentRect, dx, dy); break;
                    case RESIZE_T: resizeBox(teacherRect, handleIdx, nx, ny); break;
                    case RESIZE_S: resizeBox(studentRect, handleIdx, nx, ny); break;
                }
                lastNx = nx; lastNy = ny;
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragMode = NONE; handleIdx = -1;
                return true;
        }
        return false;
    }

    /** 找最近的控制点，返回索引；若超出热区则返回 -1。 */
    private int nearestHandle(float nx, float ny, RectF rect, int w, int h, float hitR) {
        RectF px = toPx(rect, w, h);
        float[] cx = handleCx(px);
        float[] cy = handleCy(px);
        // 换算回归一化坐标
        float bestDist = Float.MAX_VALUE; int bestIdx = -1;
        for (int i = 0; i < HANDLE_COUNT; i++) {
            float d = dist(nx, ny, cx[i] / w, cy[i] / h);
            if (d < hitR && d < bestDist) { bestDist = d; bestIdx = i; }
        }
        return bestIdx;
    }

    /** 整体移动框，不超出画面边界。 */
    private void moveBox(RectF rect, float dx, float dy) {
        float bw = rect.width(), bh = rect.height();
        float newL = Math.max(0, Math.min(1 - bw, rect.left + dx));
        float newT = Math.max(0, Math.min(1 - bh, rect.top  + dy));
        rect.set(newL, newT, newL + bw, newT + bh);
    }

    /**
     * 通过控制点调整框大小。
     * 控制点索引：0=左上 1=上中 2=右上 3=左中 4=右中 5=左下 6=下中 7=右下
     */
    private void resizeBox(RectF rect, int idx, float nx, float ny) {
        nx = Math.max(0, Math.min(1, nx));
        ny = Math.max(0, Math.min(1, ny));

        float newL = rect.left, newT = rect.top,
              newR = rect.right, newB = rect.bottom;

        // 根据控制点索引决定修改哪条边
        boolean affectLeft  = (idx == 0 || idx == 3 || idx == 5);
        boolean affectRight = (idx == 2 || idx == 4 || idx == 7);
        boolean affectTop   = (idx == 0 || idx == 1 || idx == 2);
        boolean affectBot   = (idx == 5 || idx == 6 || idx == 7);

        if (affectLeft)  newL = Math.min(nx, newR - MIN_BOX_SIZE);
        if (affectRight) newR = Math.max(nx, newL + MIN_BOX_SIZE);
        if (affectTop)   newT = Math.min(ny, newB - MIN_BOX_SIZE);
        if (affectBot)   newB = Math.max(ny, newT + MIN_BOX_SIZE);

        // 夹紧到画面范围
        newL = Math.max(0, newL); newT = Math.max(0, newT);
        newR = Math.min(1, newR); newB = Math.min(1, newB);

        rect.set(newL, newT, newR, newB);
    }

    // ── 坐标工具 ─────────────────────────────────────────────

    private RectF toPx(RectF norm, int w, int h) {
        return new RectF(norm.left * w, norm.top * h,
                norm.right * w, norm.bottom * h);
    }

    private float dist(float x1, float y1, float x2, float y2) {
        float dx = x1 - x2, dy = y1 - y2;
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    // ── 输出接口 ─────────────────────────────────────────────

    public int[] getTeacherRoiPx(int videoW, int videoH) {
        return normToVideoPx(teacherRect, videoW, videoH);
    }

    public int[] getStudentRoiPx(int videoW, int videoH) {
        return normToVideoPx(studentRect, videoW, videoH);
    }

    private int[] normToVideoPx(RectF norm, int vw, int vh) {
        return new int[]{
            (int)(norm.left * vw),
            (int)(norm.top  * vh),
            (int)(norm.width()  * vw),
            (int)(norm.height() * vh),
        };
    }
}
