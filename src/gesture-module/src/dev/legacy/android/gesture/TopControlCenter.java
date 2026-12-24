package dev.legacy.android.gesture;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.RelativeLayout;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

public final class TopControlCenter {
    public static final String TAG = "LegacyGesture";
    private static final float SWIPE_TRIGGER_PX = 32f;
    private static final float SLOW_VELOCITY_PX_S = 200f;
    private static final float MIN_FLING_PX_S = 600f;

    private static Class<?> sUpSlideClass;
    private static Class<?> sPanelClass;
    private static ClassLoader sClassLoader;
    private static boolean sInPerformCollapse = false;

    private TopControlCenter() {}

    public static void install(ClassLoader cl) {
        sClassLoader = cl;
        sUpSlideClass = XposedHelpers.findClass(
                "com.android.systemui.vivo.common.upslide.UpSlideTransparentView", cl);
        sPanelClass = XposedHelpers.findClass(
                "com.android.systemui.vivo.common.upslide.UpSlidePanelView", cl);
        Class<?> psbClass = XposedHelpers.findClass(
                "com.android.systemui.statusbar.phone.PhoneStatusBar", cl);

        XposedHelpers.findAndHookMethod(psbClass, "addUpSlideTransparentView", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                try {
                    Object bar = param.thisObject;
                    Object view = XposedHelpers.getObjectField(bar, "mUpSlideTransparentView");
                    if (view == null) {
                        Log.w(TAG, "mUpSlideTransparentView is null after add");
                        return;
                    }
                    configureControlCenter(view);
                    applyWindowLayout(view);
                    Log.i(TAG, "control center configured for top-right gesture");
                } catch (Throwable t) {
                    Log.e(TAG, "configure control center failed", t);
                    XposedBridge.log(t);
                }
            }
        });

        XposedHelpers.findAndHookMethod(psbClass, "makeExpandedVisible", boolean.class, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                refreshLayout(param.thisObject, "makeExpandedVisible");
            }
        });

        XposedHelpers.findAndHookMethod(psbClass, "makeExpandedInvisible", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                refreshLayout(param.thisObject, "makeExpandedInvisible");
            }
        });

        XposedHelpers.findAndHookMethod(sUpSlideClass, "updateLayoutParams",
                boolean.class, boolean.class, int.class, int.class, boolean.class,
                new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            applyWindowLayout(param.thisObject);
                        } catch (Throwable t) {
                            Log.e(TAG, "applyWindowLayout in updateLayoutParams failed", t);
                        }
                    }
                });

        XposedHelpers.findAndHookMethod(sUpSlideClass, "drawPanel", float.class, float.class,
                new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        try {
                            Object view = param.thisObject;
                            if (XposedHelpers.getIntField(view, "currRotation") != 0) {
                                return;
                            }
                            int drawer = XposedHelpers.getIntField(view, "mDrawerLength");
                            float rawY = ((Float) param.args[1]).floatValue();
                            int h = (int) rawY;
                            if (h < 0) h = 0;
                            if (h > drawer) h = drawer;
                            Object panel = XposedHelpers.getObjectField(view, "mUpSlidePanelView");
                            XposedHelpers.callMethod(panel, "setMeasureSpec", Integer.valueOf(-100), Integer.valueOf(h));
                            param.setResult(null);
                        } catch (Throwable t) {
                            Log.e(TAG, "drawPanel hook failed", t);
                        }
                    }
                });

        XposedHelpers.findAndHookMethod(sUpSlideClass, "touchInside", float.class, float.class,
                new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        try {
                            Object view = param.thisObject;
                            if (XposedHelpers.getIntField(view, "currRotation") != 0) {
                                return;
                            }
                            int drawer = XposedHelpers.getIntField(view, "mDrawerLength");
                            float y = ((Float) param.args[1]).floatValue();
                            param.setResult(Boolean.valueOf(y >= 0f && y <= (float) drawer));
                        } catch (Throwable t) {
                            Log.e(TAG, "touchInside hook failed", t);
                        }
                    }
                });

        XposedHelpers.findAndHookMethod(sUpSlideClass, "touchShade", float.class, float.class,
                new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        try {
                            Object view = param.thisObject;
                            if (XposedHelpers.getIntField(view, "currRotation") != 0) {
                                return;
                            }
                            Object hs = XposedHelpers.callMethod(view, "getShadeHeight");
                            int shade = hs instanceof Integer ? ((Integer) hs).intValue() : 48;
                            float y = ((Float) param.args[1]).floatValue();
                            param.setResult(Boolean.valueOf(y <= (float) shade));
                        } catch (Throwable t) {
                            Log.e(TAG, "touchShade hook failed", t);
                        }
                    }
                });

        XposedHelpers.findAndHookMethod(sUpSlideClass, "touchDrager", float.class, float.class,
                new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        try {
                            Object view = param.thisObject;
                            if (XposedHelpers.getIntField(view, "currRotation") != 0) {
                                return;
                            }
                            int drawer = XposedHelpers.getIntField(view, "mDrawerLength");
                            int content = XposedHelpers.getIntField(view, "mDrawerContentLength");
                            float y = ((Float) param.args[1]).floatValue();
                            param.setResult(Boolean.valueOf(y >= (float) content && y <= (float) drawer));
                        } catch (Throwable t) {
                            Log.e(TAG, "touchDrager hook failed", t);
                        }
                    }
                });

        XposedHelpers.findAndHookMethod(sUpSlideClass, "onInterceptTouchEvent", MotionEvent.class,
                new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        try {
                            Object view = param.thisObject;
                            if (XposedHelpers.getIntField(view, "currRotation") == 0
                                    && XposedHelpers.getIntField(view, "mState") == 3) {
                                param.setResult(Boolean.TRUE);
                            }
                        } catch (Throwable t) {
                            Log.e(TAG, "onInterceptTouchEvent hook failed", t);
                        }
                    }
                });

        XposedHelpers.findAndHookMethod(sUpSlideClass, "onTouchEvent", MotionEvent.class,
                new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        try {
                            Object view = param.thisObject;
                            if (XposedHelpers.getIntField(view, "currRotation") != 0
                                    || XposedHelpers.getIntField(view, "mState") != 3) {
                                return;
                            }
                            handleCollapsedTouch(view, param);
                        } catch (Throwable t) {
                            Log.e(TAG, "onTouchEvent hook failed", t);
                        }
                    }
                });

        XposedHelpers.findAndHookMethod(sUpSlideClass, "startPanelAnim", float.class, int.class,
                new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        try {
                            Object view = param.thisObject;
                            if (XposedHelpers.getIntField(view, "currRotation") != 0) {
                                return;
                            }
                            int style = ((Integer) param.args[1]).intValue();
                            if (style != 0 || sInPerformCollapse) {
                                return;
                            }
                            float f = ((Float) param.args[0]).floatValue();
                            Object panel = XposedHelpers.getObjectField(view, "mUpSlidePanelView");
                            int h = ((Integer) XposedHelpers.callMethod(panel, "getHeightMeasureSpecValue")).intValue();
                            int drawer = XposedHelpers.getIntField(view, "mDrawerLength");
                            float out;
                            if (Math.abs(f) < SLOW_VELOCITY_PX_S) {
                                boolean open = h > drawer / 2;
                                out = open ? -MIN_FLING_PX_S : MIN_FLING_PX_S;
                            } else {
                                out = -f;
                            }
                            Log.d(TAG, "startPanelAnim top mode: f=" + f + " h=" + h + " -> " + out);
                            param.args[0] = Float.valueOf(out);
                        } catch (Throwable t) {
                            Log.e(TAG, "startPanelAnim hook failed", t);
                        }
                    }
                });

        XposedHelpers.findAndHookMethod(sUpSlideClass, "performCollapse", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                sInPerformCollapse = true;
            }

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                sInPerformCollapse = false;
            }
        });

        XposedHelpers.findAndHookMethod(sUpSlideClass, "setContentBlurBg", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    Object blurView = XposedHelpers.getObjectField(param.thisObject, "mBlurView");
                    if (blurView instanceof View) {
                        ((View) blurView).setBackground(null);
                    }
                    param.setResult(null);
                } catch (Throwable t) {
                    Log.e(TAG, "setContentBlurBg hook failed", t);
                }
            }
        });

        XposedHelpers.findAndHookMethod(sUpSlideClass, "onExpandStarted", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                try {
                    Object view = param.thisObject;
                    Object blurView = XposedHelpers.getObjectField(view, "mBlurView");
                    if (blurView instanceof View) {
                        ((View) blurView).setBackground(null);
                    }
                    Object helper = XposedHelpers.getObjectField(view, "mVivoUpSlideHelper");
                    Object root = helper != null ? XposedHelpers.getObjectField(helper, "mRoot") : null;
                    if (root instanceof View) {
                        View v = (View) root;
                        v.setBackgroundDrawable(makeTopSheetBackground(((View) view).getContext()));
                    }
                } catch (Throwable t) {
                    Log.e(TAG, "onExpandStarted background hook failed", t);
                }
            }
        });

        Log.i(TAG, "TopControlCenter hooks installed");
    }

    private static void refreshLayout(Object bar, String why) {
        try {
            Object view = XposedHelpers.getObjectField(bar, "mUpSlideTransparentView");
            if (view != null) {
                applyWindowLayout(view);
                Log.d(TAG, "layout refreshed after " + why);
            }
        } catch (Throwable t) {
            Log.e(TAG, "refreshLayout failed", t);
        }
    }

    private static void configureControlCenter(Object viewObj) {
        View view = (View) viewObj;
        Object blurView = XposedHelpers.getObjectField(viewObj, "mBlurView");
        if (blurView instanceof View) {
            ((View) blurView).setBackground(null);
        }
        Object panel = XposedHelpers.getObjectField(viewObj, "mUpSlidePanelView");
        Object helper = XposedHelpers.getObjectField(viewObj, "mVivoUpSlideHelper");
        if (helper == null) {
            Log.w(TAG, "helper is null in configure");
            return;
        }
        Object rootObj = XposedHelpers.getObjectField(helper, "mRoot");
        if (rootObj instanceof View) {
            View root = (View) rootObj;
            ViewGroup.LayoutParams rlp = root.getLayoutParams();
            if (rlp instanceof FrameLayout.LayoutParams) {
                FrameLayout.LayoutParams flp = (FrameLayout.LayoutParams) rlp;
                flp.gravity = Gravity.TOP;
                root.setLayoutParams(flp);
            }
        }
        Object contentObj = XposedHelpers.getObjectField(helper, "mContent");
        if (contentObj instanceof View) {
            View content = (View) contentObj;
            ViewGroup.LayoutParams lp = content.getLayoutParams();
            if (lp instanceof RelativeLayout.LayoutParams) {
                RelativeLayout.LayoutParams rlp = (RelativeLayout.LayoutParams) lp;
                rlp.removeRule(RelativeLayout.BELOW);
                rlp.removeRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
                rlp.removeRule(RelativeLayout.LEFT_OF);
                rlp.removeRule(RelativeLayout.RIGHT_OF);
                rlp.addRule(RelativeLayout.ALIGN_PARENT_TOP);
                rlp.addRule(RelativeLayout.CENTER_HORIZONTAL);
                content.setLayoutParams(rlp);
                float d = view.getResources().getDisplayMetrics().density;
                int padTop = Math.round(12f * d);
                content.setPadding(content.getPaddingLeft(), padTop,
                        content.getPaddingRight(), content.getPaddingBottom());
                Log.i(TAG, "control center content moved to top, padTop=" + padTop);
            } else {
                Log.w(TAG, "unexpected content LayoutParams: " + lp);
            }
        }
        Object dragerObj = XposedHelpers.getObjectField(helper, "mDrager_0");
        if (dragerObj instanceof View) {
            View drager = (View) dragerObj;
            ViewGroup.LayoutParams lp = drager.getLayoutParams();
            if (lp instanceof RelativeLayout.LayoutParams) {
                RelativeLayout.LayoutParams rlp = (RelativeLayout.LayoutParams) lp;
                rlp.removeRule(RelativeLayout.ALIGN_PARENT_TOP);
                rlp.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
                rlp.addRule(RelativeLayout.CENTER_HORIZONTAL);
                drager.setLayoutParams(rlp);
                drager.setRotation(180f);
                Log.i(TAG, "control center handle moved to bottom");
            } else {
                Log.w(TAG, "unexpected drager LayoutParams: " + lp);
            }
        }
        if (panel instanceof View) {
            View pv = (View) panel;
            ViewGroup.LayoutParams lp = pv.getLayoutParams();
            if (lp instanceof FrameLayout.LayoutParams) {
                FrameLayout.LayoutParams flp = (FrameLayout.LayoutParams) lp;
                flp.gravity = Gravity.TOP;
                pv.setLayoutParams(flp);
            }
        }
        if (view.getWidth() <= 0 && view.getResources() != null) {
            Log.d(TAG, "screen width=" + view.getResources().getDisplayMetrics().widthPixels
                    + " height=" + view.getResources().getDisplayMetrics().heightPixels);
        }
    }

    private static void applyWindowLayout(Object viewObj) {
        if (!(viewObj instanceof View)) {
            return;
        }
        View view = (View) viewObj;
        if (XposedHelpers.getIntField(viewObj, "currRotation") != 0) {
            return;
        }
        int state = XposedHelpers.getIntField(viewObj, "mState");
        WindowManager.LayoutParams lp = null;
        try {
            lp = (WindowManager.LayoutParams) view.getLayoutParams();
        } catch (Throwable t) {
            return;
        }
        if (lp == null) {
            return;
        }
        int screenWidth = view.getResources().getDisplayMetrics().widthPixels;
        int gripWidth = Math.round(screenWidth * 0.30f);
        int shadeHeight = 48;
        try {
            Object hs = XposedHelpers.callMethod(view, "getShadeHeight");
            if (hs instanceof Integer && ((Integer) hs).intValue() > 0) {
                shadeHeight = ((Integer) hs).intValue();
            }
        } catch (Throwable ignored) {
        }

        boolean collapsed = (state == 3);
        int newW = collapsed ? gripWidth : WindowManager.LayoutParams.MATCH_PARENT;
        int newH = collapsed ? shadeHeight : WindowManager.LayoutParams.MATCH_PARENT;
        int newGravity = collapsed ? (Gravity.TOP | Gravity.RIGHT) : (Gravity.TOP | Gravity.LEFT);

        boolean shadeExpanded = false;
        try {
            Object bar = XposedHelpers.getObjectField(viewObj, "mBar");
            if (bar != null) {
                Object r = XposedHelpers.callMethod(bar, "isExpand");
                if (r instanceof Boolean) {
                    shadeExpanded = ((Boolean) r).booleanValue();
                }
            }
        } catch (Throwable ignored) {
        }

        boolean touchable = !collapsed || !shadeExpanded;
        boolean changed = false;
        if (lp.width != newW) { lp.width = newW; changed = true; }
        if (lp.height != newH) { lp.height = newH; changed = true; }
        if (lp.gravity != newGravity) { lp.gravity = newGravity; changed = true; }
        if (touchable && (lp.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) != 0) {
            lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            changed = true;
        } else if (!touchable && (lp.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) == 0) {
            lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            changed = true;
        }
        if (changed) {
            try {
                WindowManager wm = (WindowManager) XposedHelpers.getObjectField(viewObj, "mWindowManager");
                if (wm == null) {
                    wm = (WindowManager) view.getContext().getSystemService(Context.WINDOW_SERVICE);
                }
                if (wm != null) {
                    wm.updateViewLayout(view, lp);
                }
                Log.d(TAG, "window lp updated state=" + state + " " + newW + "x" + newH
                        + " gravity=" + newGravity + " touchable=" + touchable + " shade=" + shadeExpanded);
            } catch (Throwable t) {
                Log.e(TAG, "updateViewLayout failed", t);
            }
        }

        // Keep the sheet anchored at the top edge of the screen.
        Object panel = XposedHelpers.getObjectField(viewObj, "mUpSlidePanelView");
        if (panel instanceof View) {
            View pv = (View) panel;
            ViewGroup.LayoutParams plp = pv.getLayoutParams();
            if (plp instanceof FrameLayout.LayoutParams) {
                FrameLayout.LayoutParams flp = (FrameLayout.LayoutParams) plp;
                if (flp.gravity != Gravity.TOP) {
                    flp.gravity = Gravity.TOP;
                    pv.setLayoutParams(flp);
                }
            }
        }
        Object helper = XposedHelpers.getObjectField(viewObj, "mVivoUpSlideHelper");
        if (helper != null) {
            Object rootObj = XposedHelpers.getObjectField(helper, "mRoot");
            if (rootObj instanceof View) {
                View root = (View) rootObj;
                ViewGroup.LayoutParams rlp = root.getLayoutParams();
                if (rlp instanceof FrameLayout.LayoutParams) {
                    FrameLayout.LayoutParams flp = (FrameLayout.LayoutParams) rlp;
                    if (flp.gravity != Gravity.TOP) {
                        flp.gravity = Gravity.TOP;
                        root.setLayoutParams(flp);
                    }
                }
            }
        }
    }

    private static void handleCollapsedTouch(Object view, XC_MethodHook.MethodHookParam param) {
        MotionEvent ev = (MotionEvent) param.args[0];
        int action = ev.getActionMasked();
        float x = ev.getRawX();
        float y = ev.getRawY();
        if (action == MotionEvent.ACTION_DOWN) {
            boolean disabled = false;
            try {
                Object d = XposedHelpers.callMethod(view, "isExpandDisabled");
                disabled = Boolean.TRUE.equals(d);
            } catch (Throwable ignored) {
            }
            boolean shadeExpanded = false;
            try {
                Object bar = XposedHelpers.getObjectField(view, "mBar");
                if (bar != null) {
                    Object r = XposedHelpers.callMethod(bar, "isExpand");
                    shadeExpanded = Boolean.TRUE.equals(r);
                }
            } catch (Throwable ignored) {
            }
            if (disabled || shadeExpanded) {
                Log.d(TAG, "collapsed touch ignored disabled=" + disabled + " shade=" + shadeExpanded);
                param.setResult(Boolean.TRUE);
                return;
            }
            XposedHelpers.setFloatField(view, "startX", x);
            XposedHelpers.setFloatField(view, "startY", y);
            XposedHelpers.setObjectField(view, "mStartTime", Long.valueOf(System.currentTimeMillis()));
            XposedHelpers.setBooleanField(view, "mClickFlag", false);
            XposedHelpers.setBooleanField(view, "mSlidingOut", false);
            try {
                Class<?> trackerClass = XposedHelpers.findClass(
                        "com.android.systemui.vivo.common.upslide.UpSlidePanelView$FlingTracker", sClassLoader);
                Object tracker = XposedHelpers.callStaticMethod(trackerClass, "obtain");
                XposedHelpers.setObjectField(view, "mVelocityTracker", tracker);
            } catch (Throwable t) {
                Log.e(TAG, "obtain tracker failed", t);
            }
            XposedHelpers.callMethod(view, "trackMovement", ev);
            Log.d(TAG, "top-right touch down x=" + x + " y=" + y);
            param.setResult(Boolean.TRUE);
            return;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            Object tracker = XposedHelpers.getObjectField(view, "mVelocityTracker");
            if (tracker == null) {
                param.setResult(Boolean.TRUE);
                return;
            }
            XposedHelpers.callMethod(view, "trackMovement", ev);
            float startX = XposedHelpers.getFloatField(view, "startX");
            float startY = XposedHelpers.getFloatField(view, "startY");
            float dy = y - startY;
            float dx = x - startX;
            if (dy > SWIPE_TRIGGER_PX && Math.abs(dy) > Math.abs(dx)) {
                boolean disabled = false;
                try {
                    Object d = XposedHelpers.callMethod(view, "isExpandDisabled");
                    disabled = Boolean.TRUE.equals(d);
                } catch (Throwable ignored) {
                }
                boolean shadeExpanded = false;
                try {
                    Object bar = XposedHelpers.getObjectField(view, "mBar");
                    if (bar != null) {
                        Object r = XposedHelpers.callMethod(bar, "isExpand");
                        shadeExpanded = Boolean.TRUE.equals(r);
                    }
                } catch (Throwable ignored) {
                }
                if (!disabled && !shadeExpanded) {
                    XposedHelpers.callMethod(view, "onExpandStarted");
                    XposedHelpers.setBooleanField(view, "mSlidingOut", true);
                    Object panel = XposedHelpers.getObjectField(view, "mUpSlidePanelView");
                    XposedHelpers.callMethod(panel, "setVisibility", Integer.valueOf(View.VISIBLE));
                    XposedHelpers.callMethod(view, "drawPanel", Float.valueOf(x), Float.valueOf(y));
                    Log.i(TAG, "control center expanding from top-right dy=" + dy + " y=" + y);
                }
            }
            param.setResult(Boolean.TRUE);
            return;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            Object tracker = XposedHelpers.getObjectField(view, "mVelocityTracker");
            if (tracker != null) {
                try {
                    XposedHelpers.callMethod(tracker, "recycle");
                } catch (Throwable ignored) {
                }
                XposedHelpers.setObjectField(view, "mVelocityTracker", null);
            }
            param.setResult(Boolean.TRUE);
        }
    }

    private static GradientDrawable makeTopSheetBackground(Context context) {
        float d = context.getResources().getDisplayMetrics().density;
        float r = 16f * d;
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(0xFAFFFFFF);
        gd.setCornerRadii(new float[]{0f, 0f, 0f, 0f, r, r, r, r});
        return gd;
    }

    public static void log(String msg, Throwable t) {
        Log.e(TAG, msg, t);
        XposedBridge.log(t);
    }
}
