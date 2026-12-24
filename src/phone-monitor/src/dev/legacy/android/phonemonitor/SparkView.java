package dev.legacy.android.phonemonitor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

public class SparkView extends View {
    private float[] mPrimary = new float[0];
    private float[] mSecondary = null;
    private int mColor1 = 0xFF4DA3FF;
    private int mColor2 = 0xFFF5A623;
    private boolean mFill = true;
    private float mFixedMax = 100f;

    private final Paint mGridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mPath = new Path();
    private final Path mFillPath = new Path();

    public SparkView(Context context) {
        super(context);
        float density = context.getResources().getDisplayMetrics().density;
        mGridPaint.setColor(0x14FFFFFF);
        mGridPaint.setStrokeWidth(Math.max(1f, density * 0.6f));
        mLinePaint.setStyle(Paint.Style.STROKE);
        mLinePaint.setStrokeWidth(Math.max(1.5f, density * 1.2f));
        mLinePaint.setStrokeJoin(Paint.Join.ROUND);
        mLinePaint.setStrokeCap(Paint.Cap.ROUND);
        mFillPaint.setStyle(Paint.Style.FILL);
        mDotPaint.setStyle(Paint.Style.FILL);
    }

    public void setSeries(float[] primary, float[] secondary, int color1, int color2,
                          boolean fill, float fixedMax) {
        mPrimary = primary;
        mSecondary = secondary;
        mColor1 = color1;
        mColor2 = color2;
        mFill = fill;
        mFixedMax = fixedMax;
        invalidate();
    }

    private float computeMax() {
        if (mFixedMax > 0f) return mFixedMax;
        float max = 0f;
        if (mPrimary != null) {
            for (float v : mPrimary) if (v > max) max = v;
        }
        if (mSecondary != null) {
            for (float v : mSecondary) if (v > max) max = v;
        }
        if (max <= 0f) return 1f;
        max *= 1.1f;
        float[] steps = {1f, 2f, 4f, 8f, 16f, 32f, 64f, 128f, 256f, 512f, 1024f, 2048f,
                4096f, 8192f};
        for (float s : steps) {
            if (max <= s) return s;
        }
        return max;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float pad = 2f;
        float drawH = h - pad * 2f;
        for (int i = 1; i <= 3; i++) {
            float y = pad + drawH * (i / 4f);
            canvas.drawLine(0, y, w, y, mGridPaint);
        }

        float max = computeMax();
        drawSeries(canvas, mPrimary, mColor1, w, h, pad, drawH, max, true);
        if (mSecondary != null && mSecondary.length > 0) {
            drawSeries(canvas, mSecondary, mColor2, w, h, pad, drawH, max, false);
        }
    }

    private void drawSeries(Canvas canvas, float[] values, int color,
                            int w, int h, float pad, float drawH, float max, boolean primary) {
        if (values == null || values.length < 2) return;
        int n = values.length;
        float left = 0f;
        float right = w - 1f;
        float stepX = (right - left) / (n - 1);
        mPath.reset();
        mFillPath.reset();
        float firstX = left;
        float firstY = h - pad;
        for (int i = 0; i < n; i++) {
            float v = values[i];
            if (v < 0f) v = 0f;
            if (v > max) v = max;
            float x = left + stepX * i;
            float y = h - pad - (v / max) * (drawH - 1f);
            if (i == 0) {
                mPath.moveTo(x, y);
                firstX = x;
                firstY = y;
            } else {
                mPath.lineTo(x, y);
            }
        }
        if (primary && mFill) {
            mFillPath.set(mPath);
            mFillPath.lineTo(right, h - pad);
            mFillPath.lineTo(firstX, h - pad);
            mFillPath.close();
            mFillPaint.setShader(null);
            int base = (color & 0x00FFFFFF) | 0x33000000;
            mFillPaint.setColor(base);
            canvas.drawPath(mFillPath, mFillPaint);
        }
        mLinePaint.setColor(color);
        mLinePaint.setShader(null);
        canvas.drawPath(mPath, mLinePaint);
        // latest point
        float last = values[n - 1];
        if (last < 0f) last = 0f;
        if (last > max) last = max;
        float lx = right;
        float ly = h - pad - (last / max) * (drawH - 1f);
        mDotPaint.setColor(color);
        canvas.drawCircle(lx, ly, Math.max(1.6f, getResources().getDisplayMetrics().density * 1.7f), mDotPaint);
    }
}
