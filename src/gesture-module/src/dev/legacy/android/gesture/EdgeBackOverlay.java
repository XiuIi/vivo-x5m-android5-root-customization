package dev.legacy.android.gesture;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.InputEvent;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import java.lang.reflect.Method;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

public final class EdgeBackOverlay {
    private static final String TAG = TopControlCenter.TAG;
    private static final int WINDOW_TYPE = 2014;
    private static final int TOP_MARGIN_PX = 48;
    private static final int BOTTOM_MARGIN_PX = 48;
    private static final float EDGE_WIDTH_DP = 16f;
    private static final float SWIPE_THRESHOLD_DP = 18f;

    private static boolean sHooksInstalled = false;
    private static EdgeBackOverlay sInstance;

    private final Context mContext;
    private final WindowManager mWindowManager;
    private final WindowHolder mLeft;
    private final WindowHolder mRight;
    private final int mSwipeThreshold;
    private final int mFullHeight;
    private final int mImeHeight;
    private boolean mKeyguardShowing = false;
    private boolean mImeVisible = false;
    private boolean mTouchable = true;
    private int mCurrentHeight;

    private EdgeBackOverlay(Context context, WindowManager wm, int barState) {
        mContext = context;
        mWindowManager = wm;
        mKeyguardShowing = (barState != 0);
        float density = context.getResources().getDisplayMetrics().density;
        int screenW = context.getResources().getDisplayMetrics().widthPixels;
        int screenH = context.getResources().getDisplayMetrics().heightPixels;
        int edgeW = Math.max(1, Math.round(EDGE_WIDTH_DP * density));
        mFullHeight = Math.max(1, screenH - TOP_MARGIN_PX - BOTTOM_MARGIN_PX);
        int imeReserve = Math.round(screenH * 0.46f);
        mImeHeight = Math.max(1, screenH - imeReserve - TOP_MARGIN_PX);
        mCurrentHeight = mFullHeight;
        mSwipeThreshold = Math.max(1, Math.round(SWIPE_THRESHOLD_DP * density));

        boolean initiallyTouchable = !mKeyguardShowing;
        mTouchable = initiallyTouchable;
        mLeft = addEdgeWindow(0, "LegacyEdgeBackLeft", true, edgeW, mCurrentHeight);
        mRight = addEdgeWindow(screenW - edgeW, "LegacyEdgeBackRight", false, edgeW, mCurrentHeight);
    }

    public static void installHooks(ClassLoader cl) {
        if (sHooksInstalled) return;
        sHooksInstalled = true;
        try {
            Class<?> psbClass = XposedHelpers.findClass(
                    "com.android.systemui.statusbar.phone.PhoneStatusBar", cl);

            XposedHelpers.findAndHookMethod(psbClass, "addUpSlideTransparentView", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    ensureOverlay(param.thisObject);
                }
            });

            XposedHelpers.findAndHookMethod(psbClass, "setBarState", int.class, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        int state = ((Integer) param.args[0]).intValue();
                        if (sInstance != null) {
                            sInstance.onBarState(state);
                        }
                    } catch (Throwable t) {
                        Log.e(TAG, "edge setBarState hook failed", t);
                    }
                }
            });

            XposedHelpers.findAndHookMethod(psbClass, "setImeWindowStatus",
                    android.os.IBinder.class, int.class, int.class, boolean.class,
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            try {
                                int vis = ((Integer) param.args[1]).intValue();
                                if (sInstance != null) {
                                    sInstance.onImeState((vis & 2) != 0);
                                }
                            } catch (Throwable t) {
                                Log.e(TAG, "edge setImeWindowStatus hook failed", t);
                            }
                        }
                    });
            Log.i(TAG, "EdgeBackOverlay hooks installed");
        } catch (Throwable t) {
            Log.e(TAG, "EdgeBackOverlay installHooks failed", t);
            XposedBridge.log(t);
        }
    }

    private static void ensureOverlay(Object phoneStatusBar) {
        if (sInstance != null) return;
        try {
            Context ctx = (Context) XposedHelpers.getObjectField(phoneStatusBar, "mContext");
            WindowManager wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
            int barState = 0;
            try {
                barState = XposedHelpers.getIntField(phoneStatusBar, "mState");
            } catch (Throwable ignored) {
            }
            sInstance = new EdgeBackOverlay(ctx, wm, barState);
            Log.i(TAG, "EdgeBackOverlay windows added barState=" + barState);
        } catch (Throwable t) {
            Log.e(TAG, "ensureOverlay edge failed", t);
            XposedBridge.log(t);
        }
    }

    private WindowHolder addEdgeWindow(int x, String title, boolean leftSide, int w, int h) {
        try {
            EdgeView view = new EdgeView(mContext, leftSide, mSwipeThreshold,
                    mContext.getResources().getDisplayMetrics().density);
            view.setBackgroundColor(Color.TRANSPARENT);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams();
            lp.type = WINDOW_TYPE;
            lp.width = w;
            lp.height = h;
            lp.x = x;
            lp.y = TOP_MARGIN_PX;
            lp.format = PixelFormat.TRANSLUCENT;
            lp.gravity = Gravity.TOP | Gravity.LEFT;
            lp.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
            if (!mTouchable) {
                lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            }
            lp.setTitle(title);
            mWindowManager.addView(view, lp);
            return new WindowHolder(view, lp);
        } catch (Throwable t) {
            Log.e(TAG, "addEdgeWindow " + title + " failed", t);
            return null;
        }
    }

    private void onBarState(int state) {
        boolean keyguard = (state != 0);
        if (keyguard != mKeyguardShowing) {
            mKeyguardShowing = keyguard;
            updateTouchableState();
        }
    }

    private void onImeState(boolean visible) {
        if (visible != mImeVisible) {
            mImeVisible = visible;
            updateTouchableState();
        }
    }

    private void updateTouchableState() {
        boolean touchable = !mKeyguardShowing;
        int desiredHeight = mImeVisible ? mImeHeight : mFullHeight;
        if (touchable == mTouchable && desiredHeight == mCurrentHeight) return;
        mTouchable = touchable;
        mCurrentHeight = desiredHeight;
        applyWindowParams(mLeft, touchable, desiredHeight);
        applyWindowParams(mRight, touchable, desiredHeight);
        Log.d(TAG, "edge back touchable=" + touchable + " height=" + desiredHeight
                + " keyguard=" + mKeyguardShowing + " ime=" + mImeVisible);
    }

    private void applyWindowParams(WindowHolder holder, boolean touchable, int height) {
        if (holder == null) return;
        int oldFlags = holder.lp.flags;
        int oldHeight = holder.lp.height;
        if (touchable) {
            holder.lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        } else {
            holder.lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        }
        holder.lp.height = height;
        if (holder.lp.flags != oldFlags || holder.lp.height != oldHeight) {
            try {
                mWindowManager.updateViewLayout(holder.view, holder.lp);
            } catch (Throwable t) {
                Log.e(TAG, "edge updateViewLayout failed", t);
            }
        }
    }

    private static final class WindowHolder {
        final View view;
        final WindowManager.LayoutParams lp;
        WindowHolder(View view, WindowManager.LayoutParams lp) {
            this.view = view;
            this.lp = lp;
        }
    }

    private static final class EdgeView extends View {
        private final boolean mLeftSide;
        private final int mThreshold;
        private final float mDensity;
        private float mDownX;
        private float mDownY;
        private boolean mTracking = false;

        EdgeView(Context context, boolean leftSide, int threshold, float density) {
            super(context);
            mLeftSide = leftSide;
            mThreshold = threshold;
            mDensity = density;
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            float x = event.getRawX();
            float y = event.getRawY();
            if (action == MotionEvent.ACTION_DOWN) {
                mDownX = x;
                mDownY = y;
                mTracking = true;
                return true;
            }
            if (action == MotionEvent.ACTION_MOVE) {
                return true;
            }
            if (action == MotionEvent.ACTION_UP) {
                if (mTracking) {
                    mTracking = false;
                    float dx = x - mDownX;
                    float dy = y - mDownY;
                    float inward = mLeftSide ? dx : -dx;
                    float absDx = Math.abs(dx);
                    float absDy = Math.abs(dy);
                    if (inward >= (float) mThreshold && absDx > absDy * 0.8f) {
                        Log.i(TAG, "edge back gesture side=" + (mLeftSide ? "left" : "right")
                                + " dx=" + dx + " dy=" + dy);
                        injectBackKey();
                    }
                }
                return true;
            }
            if (action == MotionEvent.ACTION_CANCEL) {
                mTracking = false;
                return true;
            }
            return true;
        }
    }

    private static Method sInjectMethod;
    private static Object sInputManager;

    private static void injectBackKey() {
        try {
            if (sInputManager == null || sInjectMethod == null) {
                Class<?> imClass = Class.forName("android.hardware.input.InputManager");
                sInputManager = imClass.getMethod("getInstance").invoke(null);
                sInjectMethod = imClass.getMethod("injectInputEvent", InputEvent.class, int.class);
            }
            long now = SystemClock.uptimeMillis();
            KeyEvent down = new KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK, 0);
            KeyEvent up = new KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK, 0);
            sInjectMethod.invoke(sInputManager, down, Integer.valueOf(0));
            sInjectMethod.invoke(sInputManager, up, Integer.valueOf(0));
            Log.i(TAG, "edge back key injected");
        } catch (Throwable t) {
            Log.e(TAG, "injectBackKey failed", t);
            XposedBridge.log(t);
        }
    }
}
