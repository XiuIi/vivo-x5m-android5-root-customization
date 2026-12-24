package dev.legacy.android.phonemonitor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

public class CoreBarsView extends View {
    private float[] mValues = new float[8];
    private final Paint mTrackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final float mDensity;

    public CoreBarsView(Context context) {
        super(context);
        mDensity = context.getResources().getDisplayMetrics().density;
        mTrackPaint.setColor(0xFF1E2836);
        mFillPaint.setColor(0xFF4DA3FF);
        mTextPaint.setColor(0xFF6F7C8C);
        mTextPaint.setTextSize(9f * context.getResources().getDisplayMetrics().scaledDensity);
        mTextPaint.setTextAlign(Paint.Align.CENTER);
    }

    public void setValues(float[] values) {
        if (values != null) mValues = values;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        int n = mValues.length;
        if (n <= 0) return;
        float labelH = 11f * mDensity;
        float barTop = 1f * mDensity;
        float barBottom = h - labelH;
        float barH = barBottom - barTop;
        if (barH <= 0) return;
        float gap = 4f * mDensity;
        float barW = (w - gap * (n - 1)) / n;
        float radius = Math.min(barW * 0.35f, 4f * mDensity);
        for (int i = 0; i < n; i++) {
            float x = i * (barW + gap);
            float v = mValues[i];
            if (v < 0f) v = 0f;
            if (v > 100f) v = 100f;
            mRect.set(x, barTop, x + barW, barBottom);
            canvas.drawRoundRect(mRect, radius, radius, mTrackPaint);
            float fh = Math.max(2f * mDensity, barH * v / 100f);
            mRect.set(x, barBottom - fh, x + barW, barBottom);
            if (v > 85f) {
                mFillPaint.setColor(0xFFFF7A59);
            } else if (v > 60f) {
                mFillPaint.setColor(0xFFF5A623);
            } else {
                mFillPaint.setColor(0xFF4DA3FF);
            }
            canvas.drawRoundRect(mRect, radius, radius, mFillPaint);
            canvas.drawText(String.valueOf(i), x + barW / 2f, h - 1f * mDensity, mTextPaint);
        }
    }
}
