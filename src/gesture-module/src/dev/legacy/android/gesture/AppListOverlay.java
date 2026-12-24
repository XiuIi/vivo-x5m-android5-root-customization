package dev.legacy.android.gesture;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Process;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

public class AppListOverlay extends FrameLayout {
    private static final String TAG = TopControlCenter.TAG;
    private static final int WINDOW_TYPE = 2014; // TYPE_STATUS_BAR_PANEL
    private static final int BOTTOM_ZONE_PX = 48;
    private static final float SWIPE_OPEN_PX = 72f;

    private static boolean sHooksInstalled = false;
    private static AppListOverlay sInstance = null;

    private final Context mContext;
    private final WindowManager mWindowManager;
    private final WindowManager.LayoutParams mLp;
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());

    private View mScrim;
    private LinearLayout mPanel;
    private TextView mTitle;
    private TextView mCloseAll;
    private LinearLayout mListContainer;
    private TextView mEmptyView;
    private int mScreenWidth;
    private int mScreenHeight;
    private int mPanelHeight;

    private boolean mExpanded = false;
    private boolean mAnimating = false;
    private boolean mKeyguardShowing = false;
    private boolean mShadeExpanded = false;
    private boolean mImeVisible = false;
    private boolean mReceiverRegistered = false;

    private float mDownX;
    private float mDownY;
    private boolean mTrackingSwipe = false;
    private boolean mEdgeTracking = false;
    private boolean mEdgeFromLeft = false;
    private float mEdgeDownX;
    private float mEdgeDownY;

    private List<AppEntry> mEntries = new ArrayList<AppEntry>();

    private final BroadcastReceiver mReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent == null ? null : intent.getAction();
            if (action == null) return;
            if ("android.intent.action.CLOSE_SYSTEM_DIALOGS".equals(action)
                    || "android.intent.action.SCREEN_OFF".equals(action)) {
                if (mExpanded) {
                    mMainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            collapse();
                        }
                    });
                }
            }
        }
    };

    private AppListOverlay(Context context, WindowManager wm, int barState, boolean shadeExpanded) {
        super(context);
        mContext = context;
        mWindowManager = wm;
        mScreenWidth = context.getResources().getDisplayMetrics().widthPixels;
        mScreenHeight = context.getResources().getDisplayMetrics().heightPixels;
        mPanelHeight = Math.min(mScreenHeight - dp(100), Math.round(mScreenHeight * 0.86f));
        mKeyguardShowing = (barState != 0);
        mShadeExpanded = shadeExpanded;
        setBackgroundColor(Color.TRANSPARENT);
        setFocusableInTouchMode(true);
        buildViews();

        mLp = new WindowManager.LayoutParams();
        mLp.type = WINDOW_TYPE;
        mLp.width = WindowManager.LayoutParams.MATCH_PARENT;
        mLp.height = BOTTOM_ZONE_PX;
        mLp.format = android.graphics.PixelFormat.TRANSLUCENT;
        mLp.gravity = Gravity.BOTTOM | Gravity.LEFT;
        mLp.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_FULLSCREEN;
        mLp.setTitle("LegacyAppListOverlay");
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
                        Log.e(TAG, "setBarState hook failed", t);
                    }
                }
            });

            XposedHelpers.findAndHookMethod(psbClass, "makeExpandedVisible", boolean.class,
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            if (sInstance != null) sInstance.onShadeState(true);
                        }
                    });

            XposedHelpers.findAndHookMethod(psbClass, "makeExpandedInvisible", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (sInstance != null) sInstance.onShadeState(false);
                }
            });

            XposedHelpers.findAndHookMethod(psbClass, "setImeWindowStatus",
                    IBinder.class, int.class, int.class, boolean.class,
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            try {
                                int vis = ((Integer) param.args[1]).intValue();
                                if (sInstance != null) sInstance.onImeState((vis & 2) != 0, vis);
                            } catch (Throwable t) {
                                Log.e(TAG, "setImeWindowStatus hook failed", t);
                            }
                        }
                    });
            Log.i(TAG, "AppListOverlay hooks installed");
        } catch (Throwable t) {
            Log.e(TAG, "AppListOverlay installHooks failed", t);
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
            boolean shade = false;
            try {
                Object r = XposedHelpers.callMethod(phoneStatusBar, "isExpand");
                shade = Boolean.TRUE.equals(r);
            } catch (Throwable ignored) {
            }
            AppListOverlay view = new AppListOverlay(ctx, wm, barState, shade);
            wm.addView(view, view.mLp);
            sInstance = view;
            view.updateTouchableState();
            Log.i(TAG, "AppListOverlay added barState=" + barState + " shade=" + shade);
        } catch (Throwable t) {
            Log.e(TAG, "ensureOverlay failed", t);
            XposedBridge.log(t);
        }
    }

    private void buildViews() {
        mScrim = new View(mContext);
        mScrim.setBackgroundColor(0x66000000);
        mScrim.setVisibility(View.GONE);
        mScrim.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                collapse();
            }
        });
        addView(mScrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        mPanel = new LinearLayout(mContext);
        mPanel.setOrientation(LinearLayout.VERTICAL);
        mPanel.setVisibility(View.GONE);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFFFFFFFF);
        float r = dp(18);
        bg.setCornerRadii(new float[]{r, r, r, r, 0f, 0f, 0f, 0f});
        mPanel.setBackgroundDrawable(bg);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, mPanelHeight, Gravity.BOTTOM);
        addView(mPanel, plp);

        LinearLayout header = new LinearLayout(mContext);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(22), dp(16), dp(22), dp(12));

        mTitle = new TextView(mContext);
        mTitle.setText("运行中的应用");
        mTitle.setTextColor(0xFF1A1A1A);
        mTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        mTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        mTitle.setSingleLine(true);
        header.addView(mTitle, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        mCloseAll = new TextView(mContext);
        mCloseAll.setText("全部关闭");
        mCloseAll.setTextColor(0xFFFFFFFF);
        mCloseAll.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        mCloseAll.setGravity(Gravity.CENTER);
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setColor(0xFF0095E8);
        btnBg.setCornerRadius(dp(18));
        mCloseAll.setBackgroundDrawable(btnBg);
        mCloseAll.setPadding(dp(18), dp(8), dp(18), dp(8));
        mCloseAll.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                closeAllApps();
            }
        });
        header.addView(mCloseAll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        mPanel.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View divider = new View(mContext);
        divider.setBackgroundColor(0xFFEEEEEE);
        mPanel.addView(divider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));

        ScrollView scroll = new ScrollView(mContext);
        scroll.setFillViewport(true);
        mListContainer = new LinearLayout(mContext);
        mListContainer.setOrientation(LinearLayout.VERTICAL);
        mListContainer.setPadding(0, dp(4), 0, dp(16));
        scroll.addView(mListContainer, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        mPanel.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        mEmptyView = new TextView(mContext);
        mEmptyView.setText("当前没有运行中的应用");
        mEmptyView.setTextColor(0xFF888888);
        mEmptyView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        mEmptyView.setGravity(Gravity.CENTER);
        mEmptyView.setVisibility(View.GONE);
        mPanel.addView(mEmptyView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!mReceiverRegistered) {
            IntentFilter f = new IntentFilter();
            f.addAction("android.intent.action.CLOSE_SYSTEM_DIALOGS");
            f.addAction("android.intent.action.SCREEN_OFF");
            mContext.registerReceiver(mReceiver, f);
            mReceiverRegistered = true;
        }
    }

    private int dp(float v) {
        return Math.round(v * mContext.getResources().getDisplayMetrics().density);
    }

    private void onBarState(int state) {
        boolean keyguard = (state != 0);
        if (keyguard != mKeyguardShowing) {
            mKeyguardShowing = keyguard;
            updateTouchableState();
            if (mKeyguardShowing && mExpanded) collapse();
        }
    }

    private void onShadeState(boolean expanded) {
        if (mShadeExpanded != expanded) {
            mShadeExpanded = expanded;
            updateTouchableState();
        }
    }

    private void onImeState(boolean visible, int vis) {
        Log.d(TAG, "ime state visible=" + visible + " rawVis=" + vis);
        if (mImeVisible != visible) {
            mImeVisible = visible;
            updateTouchableState();
        }
    }

    private void updateTouchableState() {
        if (mLp == null) return;
        boolean blocked = !mExpanded && (mKeyguardShowing || mShadeExpanded || mImeVisible);
        boolean touchable = mExpanded || !blocked;
        int old = mLp.flags;
        if (touchable) {
            mLp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        } else {
            mLp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        }
        if (mLp.flags != old) {
            try {
                mWindowManager.updateViewLayout(this, mLp);
                Log.d(TAG, "overlay touchable=" + touchable + " blocked=" + blocked);
            } catch (Throwable t) {
                Log.e(TAG, "updateTouchableState failed", t);
            }
        }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (mExpanded) {
            int action = event.getActionMasked();
            float x = event.getRawX();
            float y = event.getRawY();
            int edgeWidth = dp(16);
            int threshold = dp(18);
            if (action == MotionEvent.ACTION_DOWN) {
                boolean left = x <= (float) edgeWidth;
                boolean right = x >= (float) (mScreenWidth - edgeWidth);
                if (left || right) {
                    mEdgeTracking = true;
                    mEdgeFromLeft = left;
                    mEdgeDownX = x;
                    mEdgeDownY = y;
                    return true;
                }
                mEdgeTracking = false;
            } else if (mEdgeTracking) {
                if (action == MotionEvent.ACTION_UP) {
                    mEdgeTracking = false;
                    float dx = x - mEdgeDownX;
                    float dy = y - mEdgeDownY;
                    float inward = mEdgeFromLeft ? dx : -dx;
                    if (inward >= (float) threshold && Math.abs(dx) > Math.abs(dy) * 0.8f) {
                        Log.i(TAG, "edge back on app list side=" + (mEdgeFromLeft ? "left" : "right")
                                + " dx=" + dx + " dy=" + dy);
                        collapse();
                    }
                    return true;
                }
                if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_CANCEL) {
                    if (action == MotionEvent.ACTION_CANCEL) mEdgeTracking = false;
                    return true;
                }
            }
        }
        return super.dispatchTouchEvent(event);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (mExpanded && event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (event.getAction() == KeyEvent.ACTION_UP) {
                collapse();
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (mExpanded) {
            return super.onTouchEvent(event);
        }
        int action = event.getActionMasked();
        float x = event.getRawX();
        float y = event.getRawY();
        if (action == MotionEvent.ACTION_DOWN) {
            mDownX = x;
            mDownY = y;
            mTrackingSwipe = true;
            return true;
        }
        if (action == MotionEvent.ACTION_MOVE && mTrackingSwipe) {
            float dy = mDownY - y;
            float dx = Math.abs(x - mDownX);
            if (dy > SWIPE_OPEN_PX && Math.abs(dy) > dx) {
                mTrackingSwipe = false;
                expand();
            }
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            mTrackingSwipe = false;
            return true;
        }
        return super.onTouchEvent(event);
    }

    private void expand() {
        if (mExpanded || mAnimating) return;
        mExpanded = true;
        mAnimating = true;

        mLp.width = WindowManager.LayoutParams.MATCH_PARENT;
        mLp.height = WindowManager.LayoutParams.MATCH_PARENT;
        mLp.gravity = Gravity.TOP | Gravity.LEFT;
        mLp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        mLp.flags |= WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM;
        mLp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        try {
            mWindowManager.updateViewLayout(this, mLp);
        } catch (Throwable t) {
            Log.e(TAG, "expand updateViewLayout failed", t);
        }
        requestFocus();

        mScrim.setVisibility(View.VISIBLE);
        mScrim.setAlpha(0f);
        mPanel.setVisibility(View.VISIBLE);
        mPanel.setTranslationY(mPanelHeight);
        mScrim.animate().alpha(1f).setDuration(220).start();
        mPanel.animate().translationY(0f).setDuration(260)
                .setInterpolator(new DecelerateInterpolator()).start();
        mMainHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                mAnimating = false;
            }
        }, 280);

        showLoading();
        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<AppEntry> entries = loadEntries();
                mMainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (mExpanded) {
                            mEntries = entries;
                            renderEntries();
                        }
                    }
                });
            }
        }, "LegacyAppListLoader").start();
        Log.i(TAG, "app list overlay expanded");
    }

    private void collapse() {
        if (!mExpanded) return;
        if (mAnimating) {
            // still allow collapsing after open animation finishes
        }
        mAnimating = true;
        mScrim.animate().alpha(0f).setDuration(180).start();
        mPanel.animate().translationY(mPanelHeight).setDuration(220)
                .setInterpolator(new DecelerateInterpolator())
                .setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        mPanel.animate().setListener(null);
                        mPanel.setVisibility(View.GONE);
                        mScrim.setVisibility(View.GONE);
                        mExpanded = false;
                        mAnimating = false;
                        mLp.width = WindowManager.LayoutParams.MATCH_PARENT;
                        mLp.height = BOTTOM_ZONE_PX;
                        mLp.gravity = Gravity.BOTTOM | Gravity.LEFT;
                        mLp.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
                        mLp.flags &= ~WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM;
                        boolean blocked = mKeyguardShowing || mShadeExpanded || mImeVisible;
                        if (blocked) {
                            mLp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
                        } else {
                            mLp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
                        }
                        try {
                            mWindowManager.updateViewLayout(AppListOverlay.this, mLp);
                        } catch (Throwable t) {
                            Log.e(TAG, "collapse updateViewLayout failed", t);
                        }
                        Log.i(TAG, "app list overlay collapsed");
                    }
                }).start();
    }

    private void showLoading() {
        mListContainer.removeAllViews();
        mEmptyView.setVisibility(View.GONE);
        TextView tv = new TextView(mContext);
        tv.setText("正在读取应用列表…");
        tv.setTextColor(0xFF888888);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(24), dp(40), dp(24), dp(40));
        mListContainer.addView(tv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        mCloseAll.setEnabled(false);
        mCloseAll.setAlpha(0.5f);
    }

    private void renderEntries() {
        mListContainer.removeAllViews();
        int count = mEntries.size();
        mTitle.setText(count > 0 ? "运行中的应用（" + count + "）" : "运行中的应用");
        mCloseAll.setEnabled(count > 0);
        mCloseAll.setAlpha(count > 0 ? 1f : 0.45f);
        if (count == 0) {
            mEmptyView.setVisibility(View.GONE);
            TextView empty = new TextView(mContext);
            empty.setText("当前没有运行中的应用");
            empty.setTextColor(0xFF888888);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(24), dp(70), dp(24), dp(70));
            mListContainer.addView(empty, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return;
        }
        mEmptyView.setVisibility(View.GONE);
        for (int i = 0; i < count; i++) {
            final AppEntry entry = mEntries.get(i);
            mListContainer.addView(buildRow(entry));
            if (i < count - 1) {
                View line = new View(mContext);
                line.setBackgroundColor(0xFFF0F0F0);
                LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.5f)));
                llp.leftMargin = dp(74);
                mListContainer.addView(line, llp);
            }
        }
    }

    private View buildRow(final AppEntry entry) {
        LinearLayout row = new LinearLayout(mContext);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(22), dp(10), dp(18), dp(10));
        row.setMinimumHeight(dp(64));

        ImageView icon = new ImageView(mContext);
        icon.setImageDrawable(entry.icon);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(42), dp(42));
        ilp.rightMargin = dp(12);
        row.addView(icon, ilp);

        LinearLayout texts = new LinearLayout(mContext);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.rightMargin = dp(10);
        row.addView(texts, tlp);

        TextView name = new TextView(mContext);
        name.setText(entry.label);
        name.setTextColor(0xFF1A1A1A);
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(name, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView sub = new TextView(mContext);
        sub.setText(entry.subtitle);
        sub.setTextColor(0xFF888888);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        sub.setSingleLine(true);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(2);
        texts.addView(sub, slp);

        final TextView close = new TextView(mContext);
        close.setText("关闭");
        close.setTextColor(0xFF0095E8);
        close.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        close.setGravity(Gravity.CENTER);
        GradientDrawable cbg = new GradientDrawable();
        cbg.setColor(0x140095E8);
        cbg.setCornerRadius(dp(15));
        close.setBackgroundDrawable(cbg);
        close.setPadding(dp(16), dp(7), dp(16), dp(7));
        close.setClickable(true);
        close.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                close.setEnabled(false);
                close.setAlpha(0.5f);
                closeSingleApp(entry);
            }
        });
        row.addView(close, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private void closeSingleApp(final AppEntry entry) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                final boolean ok = forceStopPackage(entry.pkg);
                try {
                    Thread.sleep(350);
                } catch (InterruptedException ignored) {
                }
                final List<AppEntry> entries = loadEntries();
                mMainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!mExpanded) return;
                        mEntries = entries;
                        renderEntries();
                        Toast.makeText(mContext,
                                ok ? "已停止 " + entry.label : "停止失败：" + entry.label,
                                Toast.LENGTH_SHORT).show();
                    }
                });
            }
        }, "LegacyForceStop").start();
    }

    private void closeAllApps() {
        final List<AppEntry> snapshot = new ArrayList<AppEntry>(mEntries);
        if (snapshot.isEmpty()) return;
        mCloseAll.setEnabled(false);
        mCloseAll.setAlpha(0.5f);
        new Thread(new Runnable() {
            @Override
            public void run() {
                int okCount = 0;
                for (AppEntry e : snapshot) {
                    if (forceStopPackage(e.pkg)) {
                        okCount++;
                    }
                    try {
                        Thread.sleep(80);
                    } catch (InterruptedException ignored) {
                    }
                }
                try {
                    Thread.sleep(450);
                } catch (InterruptedException ignored) {
                }
                final int success = okCount;
                final int total = snapshot.size();
                final List<AppEntry> entries = loadEntries();
                mMainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!mExpanded) return;
                        mEntries = entries;
                        renderEntries();
                        String msg;
                        if (success == total) {
                            msg = "已关闭全部应用（" + success + " 个）";
                        } else {
                            msg = "已关闭 " + success + " 个应用，" + (total - success) + " 个失败";
                        }
                        Toast.makeText(mContext, msg, Toast.LENGTH_SHORT).show();
                    }
                });
            }
        }, "LegacyForceStopAll").start();
    }

    private boolean forceStopPackage(String pkg) {
        try {
            ActivityManager am = (ActivityManager) mContext.getSystemService(Context.ACTIVITY_SERVICE);
            Method m = ActivityManager.class.getMethod("forceStopPackage", String.class);
            m.invoke(am, pkg);
            Log.i(TAG, "forceStopPackage ok: " + pkg);
            return true;
        } catch (Throwable t) {
            Log.e(TAG, "forceStopPackage failed: " + pkg, t);
            return false;
        }
    }

    private static class AppEntry {
        String pkg;
        String label;
        Drawable icon;
        String subtitle;
        int importance;
        int serviceCount;
        List<String> processes;
        List<String> services;
    }

    private static class Temp {
        String pkg;
        List<String> processes = new ArrayList<String>();
        List<String> services = new ArrayList<String>();
        int importance = 999;
    }

    private List<AppEntry> loadEntries() {
        List<AppEntry> result = new ArrayList<AppEntry>();
        try {
            ActivityManager am = (ActivityManager) mContext.getSystemService(Context.ACTIVITY_SERVICE);
            PackageManager pm = mContext.getPackageManager();
            Set<String> homePackages = new HashSet<String>();
            try {
                Intent home = new Intent(Intent.ACTION_MAIN);
                home.addCategory(Intent.CATEGORY_HOME);
                List<ResolveInfo> ris = pm.queryIntentActivities(home, PackageManager.MATCH_DEFAULT_ONLY);
                if (ris != null) {
                    for (ResolveInfo ri : ris) {
                        if (ri.activityInfo != null && ri.activityInfo.packageName != null) {
                            homePackages.add(ri.activityInfo.packageName);
                        }
                    }
                }
            } catch (Throwable ignored) {
            }

            Map<String, Temp> map = new LinkedHashMap<String, Temp>();
            List<ActivityManager.RunningAppProcessInfo> procs = am.getRunningAppProcesses();
            if (procs != null) {
                for (ActivityManager.RunningAppProcessInfo p : procs) {
                    if (p == null || p.pkgList == null) continue;
                    if (p.pid == Process.myPid()) continue;
                    for (String pkg : p.pkgList) {
                        if (!isEligiblePackage(pm, pkg, homePackages)) continue;
                        Temp t = map.get(pkg);
                        if (t == null) {
                            t = new Temp();
                            t.pkg = pkg;
                            map.put(pkg, t);
                        }
                        if (p.processName != null && !t.processes.contains(p.processName)) {
                            t.processes.add(p.processName);
                        }
                        if (p.importance < t.importance) {
                            t.importance = p.importance;
                        }
                        break; // one eligible package per process is enough
                    }
                }
            }
            List<ActivityManager.RunningServiceInfo> svcs = am.getRunningServices(1000);
            if (svcs != null) {
                for (ActivityManager.RunningServiceInfo s : svcs) {
                    if (s == null || s.service == null) continue;
                    String pkg = s.service.getPackageName();
                    if (!isEligiblePackage(pm, pkg, homePackages)) continue;
                    Temp t = map.get(pkg);
                    if (t == null) {
                        t = new Temp();
                        t.pkg = pkg;
                        map.put(pkg, t);
                    }
                    if (s.process != null && !t.processes.contains(s.process)) {
                        t.processes.add(s.process);
                    }
                    String cls = s.service.getClassName();
                    if (cls != null && !t.services.contains(cls)) {
                        t.services.add(cls);
                    }
                    int imp = s.foreground ? ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE
                            : ActivityManager.RunningAppProcessInfo.IMPORTANCE_SERVICE;
                    if (imp < t.importance) {
                        t.importance = imp;
                    }
                }
            }

            for (Temp t : map.values()) {
                try {
                    ApplicationInfo ai = pm.getApplicationInfo(t.pkg, 0);
                    AppEntry e = new AppEntry();
                    e.pkg = t.pkg;
                    CharSequence label = ai.loadLabel(pm);
                    e.label = label != null && label.length() > 0 ? label.toString() : t.pkg;
                    Drawable icon = null;
                    try {
                        icon = ai.loadIcon(pm);
                    } catch (Throwable ignored) {
                    }
                    e.icon = icon != null ? icon : pm.getDefaultActivityIcon();
                    e.importance = t.importance;
                    e.serviceCount = t.services.size();
                    e.processes = t.processes;
                    e.services = t.services;
                    StringBuilder sb = new StringBuilder();
                    if (e.serviceCount > 0) {
                        sb.append("后台服务 ").append(e.serviceCount).append(" 个");
                        if (t.processes.size() > 1) {
                            sb.append(" · ").append(t.processes.size()).append(" 个进程");
                        }
                    } else if (!t.processes.isEmpty()) {
                        sb.append("进程 · ").append(processSummary(t.processes));
                    } else {
                        sb.append("运行中");
                    }
                    e.subtitle = sb.toString();
                    result.add(e);
                } catch (Throwable t2) {
                    Log.w(TAG, "skip pkg " + t.pkg + ": " + t2);
                }
            }
            Collections.sort(result, new Comparator<AppEntry>() {
                @Override
                public int compare(AppEntry a, AppEntry b) {
                    if (a.importance != b.importance) return a.importance - b.importance;
                    if (a.serviceCount != b.serviceCount) return b.serviceCount - a.serviceCount;
                    return a.label.compareToIgnoreCase(b.label);
                }
            });
        } catch (Throwable t) {
            Log.e(TAG, "loadEntries failed", t);
        }
        return result;
    }

    private String processSummary(List<String> processes) {
        if (processes.size() == 1) return processes.get(0);
        return processes.get(0) + " 等 " + processes.size() + " 个进程";
    }

    private boolean isEligiblePackage(PackageManager pm, String pkg, Set<String> homePackages) {
        if (pkg == null || pkg.length() == 0) return false;
        if ("android".equals(pkg)) return false;
        if (mContext.getPackageName().equals(pkg)) return false;
        if (homePackages.contains(pkg)) return false;
        try {
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            if (ai == null) return false;
            if (!ai.enabled) return false;
            if (ai.uid < Process.FIRST_APPLICATION_UID) return false;
            boolean systemApp = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
            if (systemApp) {
                Intent launch = pm.getLaunchIntentForPackage(pkg);
                if (launch == null) return false;
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
