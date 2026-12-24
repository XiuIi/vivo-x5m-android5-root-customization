package dev.legacy.android.phonemonitor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

public class MeterView extends View {
    private float mFraction = 0f;
    private int mColor = 0xFF42D392;
    private final Paint mTrackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();

    public MeterView(Context context) {
        super(context);
        mTrackPaint.setColor(0xFF223041);
    }

    public void setValue(float fraction, int color) {
        if (fraction < 0f) fraction = 0f;
        if (fraction > 1f) fraction = 1f;
        mFraction = fraction;
        mColor = color;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        float r = h / 2f;
        mRect.set(0, 0, w, h);
        canvas.drawRoundRect(mRect, r, r, mTrackPaint);
        if (mFraction > 0f) {
            float fillW = Math.max(h, w * mFraction);
            if (fillW > w) fillW = w;
            mRect.set(0, 0, fillW, h);
            mFillPaint.setColor(mColor);
            canvas.drawRoundRect(mRect, r, r, mFillPaint);
        }
    }
}
