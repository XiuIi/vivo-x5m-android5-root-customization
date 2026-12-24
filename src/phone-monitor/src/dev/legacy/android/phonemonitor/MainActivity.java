package dev.legacy.android.phonemonitor;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int COLOR_BG = 0xFF0B0F16;
    private static final int COLOR_CARD = 0xFF151B24;
    private static final int COLOR_CARD_STROKE = 0xFF1E2733;
    private static final int COLOR_TEXT = 0xFFF2F5F8;
    private static final int COLOR_SUB = 0xFF8B98A9;
    private static final int COLOR_DIM = 0xFF6F7C8C;
    private static final int COLOR_CPU = 0xFF4DA3FF;
    private static final int COLOR_RAM = 0xFF42D392;
    private static final int COLOR_STORAGE = 0xFFF5A623;
    private static final int COLOR_BATTERY = 0xFFF7D046;
    private static final int COLOR_NET_DOWN = 0xFF38D9E8;
    private static final int COLOR_NET_UP = 0xFFFF9F5A;
    private static final int COLOR_RED = 0xFFFF5D5D;
    private static final int COLOR_GREEN = 0xFF42D392;

    private static final int HISTORY = 60;
    private final float[] mCpuHist = new float[HISTORY];
    private final float[] mRamHist = new float[HISTORY];
    private final float[] mRxHist = new float[HISTORY];
    private final float[] mTxHist = new float[HISTORY];

    private StatusSampler mSampler;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat mTimeFormat = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());
    private boolean mReceiverRegistered = false;

    private TextView mClock;
    private TextView mCpuPct;
    private TextView mCpuHeadRight;
    private TextView mCpuFreq;
    private TextView mCpuLoad;
    private SparkView mSparkCpu;
    private CoreBarsView mCoreBars;

    private TextView mMemBig;
    private TextView mMemPct;
    private TextView mMemHeadRight;
    private TextView mMemAvail;
    private SparkView mSparkMem;

    private TextView mNetType;
    private TextView mNetDown;
    private TextView mNetUp;
    private SparkView mSparkNet;

    private TextView mBatteryPct;
    private TextView mBatteryTemp;
    private TextView mBatteryState;
    private TextView mBatteryInfo;
    private MeterView mMeterBattery;

    private TextView mStoragePct;
    private TextView mStorageTotal;
    private TextView mStorageAvail;
    private TextView mStorageInfo;
    private MeterView mMeterStorage;

    private TextView mFooter;

    private final Runnable mTick = new Runnable() {
        @Override
        public void run() {
            updateUi();
            mHandler.postDelayed(this, 1000L);
        }
    };

    private final BroadcastReceiver mBatteryReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (mSampler != null) {
                mSampler.updateBattery(intent);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Window window = getWindow();
        window.setStatusBarColor(COLOR_BG);
        window.setNavigationBarColor(COLOR_BG);

        mSampler = new StatusSampler(this);
        setContentView(buildUi());
        updateUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mReceiverRegistered) {
            IntentFilter filter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
            Intent sticky = registerReceiver(mBatteryReceiver, filter);
            if (sticky != null && mSampler != null) {
                mSampler.updateBattery(sticky);
            }
            mReceiverRegistered = true;
        }
        mHandler.removeCallbacks(mTick);
        mHandler.postDelayed(mTick, 350L);
    }

    @Override
    protected void onPause() {
        super.onPause();
        mHandler.removeCallbacks(mTick);
        if (mReceiverRegistered) {
            try {
                unregisterReceiver(mBatteryReceiver);
            } catch (Throwable ignored) {
            }
            mReceiverRegistered = false;
        }
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView textView(String text, int color, float sp, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(color);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        if (bold) {
            tv.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return tv;
    }

    private LinearLayout card() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(12);
        layout.setPadding(pad, dp(10), pad, dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(COLOR_CARD);
        bg.setCornerRadius(dp(16));
        bg.setStroke(Math.max(1, dp(1)), COLOR_CARD_STROKE);
        layout.setBackgroundDrawable(bg);
        return layout;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams wrapWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams spaced(int topDp, int bottomDp) {
        LinearLayout.LayoutParams lp = matchWrap();
        lp.topMargin = dp(topDp);
        lp.bottomMargin = dp(bottomDp);
        return lp;
    }

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(COLOR_BG);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int side = dp(10);
        root.setPadding(side, dp(8), side, dp(10));
        root.setBackgroundColor(COLOR_BG);

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(4), 0, dp(4), dp(8));

        LinearLayout headerLeft = new LinearLayout(this);
        headerLeft.setOrientation(LinearLayout.VERTICAL);
        TextView title = textView("手机状态", COLOR_TEXT, 21f, true);
        TextView subtitle = textView("vivo X5M · 性能监视器", COLOR_SUB, 10f, false);
        headerLeft.addView(title);
        LinearLayout.LayoutParams subLp = wrapWrap();
        subLp.topMargin = dp(1);
        headerLeft.addView(subtitle, subLp);
        header.addView(headerLeft, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout headerRight = new LinearLayout(this);
        headerRight.setOrientation(LinearLayout.VERTICAL);
        headerRight.setGravity(Gravity.END);
        mClock = textView("--:--:--", 0xFFDDE3EA, 14f, true);
        mClock.setGravity(Gravity.END);
        mClock.setSingleLine(true);
        TextView refresh = textView("每秒刷新", COLOR_DIM, 9.5f, false);
        refresh.setGravity(Gravity.END);
        headerRight.addView(mClock, new LinearLayout.LayoutParams(dp(82),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams refreshLp = new LinearLayout.LayoutParams(dp(82),
                ViewGroup.LayoutParams.WRAP_CONTENT);
        headerRight.addView(refresh, refreshLp);
        header.addView(headerRight, wrapWrap());
        root.addView(header, matchWrap());

        // CPU card
        LinearLayout cpuCard = card();
        LinearLayout cpuHeader = new LinearLayout(this);
        cpuHeader.setOrientation(LinearLayout.HORIZONTAL);
        cpuHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView cpuTitle = textView("CPU", COLOR_CPU, 13f, true);
        mCpuHeadRight = textView("8 核 · --°C", COLOR_SUB, 10f, false);
        mCpuHeadRight.setGravity(Gravity.END);
        cpuHeader.addView(cpuTitle, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        cpuHeader.addView(mCpuHeadRight, wrapWrap());
        cpuCard.addView(cpuHeader, matchWrap());

        LinearLayout cpuBody = new LinearLayout(this);
        cpuBody.setOrientation(LinearLayout.HORIZONTAL);
        cpuBody.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams bodyTop = matchWrap();
        bodyTop.topMargin = dp(1);
        mCpuPct = textView("--%", COLOR_TEXT, 28f, true);
        cpuBody.addView(mCpuPct, wrapWrap());

        LinearLayout cpuInfo = new LinearLayout(this);
        cpuInfo.setOrientation(LinearLayout.VERTICAL);
        cpuInfo.setGravity(Gravity.END);
        LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        infoLp.leftMargin = dp(8);
        mCpuFreq = textView("当前 -- MHz · 最高 -- MHz", COLOR_SUB, 10f, false);
        mCpuFreq.setGravity(Gravity.END);
        mCpuLoad = textView("负载 -- / -- / --", COLOR_SUB, 10f, false);
        mCpuLoad.setGravity(Gravity.END);
        cpuInfo.addView(mCpuFreq);
        LinearLayout.LayoutParams loadLp = wrapWrap();
        loadLp.topMargin = dp(1);
        cpuInfo.addView(mCpuLoad, loadLp);
        cpuBody.addView(cpuInfo, infoLp);
        cpuCard.addView(cpuBody, bodyTop);

        mSparkCpu = new SparkView(this);
        LinearLayout.LayoutParams cpuSparkLp = matchWrap();
        cpuSparkLp.height = dp(42);
        cpuSparkLp.topMargin = dp(4);
        cpuCard.addView(mSparkCpu, cpuSparkLp);

        mCoreBars = new CoreBarsView(this);
        LinearLayout.LayoutParams barsLp = matchWrap();
        barsLp.height = dp(34);
        barsLp.topMargin = dp(4);
        cpuCard.addView(mCoreBars, barsLp);
        root.addView(cpuCard, spaced(0, 8));

        // RAM card
        LinearLayout ramCard = card();
        LinearLayout ramHeader = new LinearLayout(this);
        ramHeader.setOrientation(LinearLayout.HORIZONTAL);
        ramHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView ramTitle = textView("内存", COLOR_RAM, 13f, true);
        mMemHeadRight = textView("总容量 --", COLOR_SUB, 10f, false);
        mMemHeadRight.setGravity(Gravity.END);
        ramHeader.addView(ramTitle, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ramHeader.addView(mMemHeadRight, wrapWrap());
        ramCard.addView(ramHeader, matchWrap());

        LinearLayout ramBody = new LinearLayout(this);
        ramBody.setOrientation(LinearLayout.HORIZONTAL);
        ramBody.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams ramBodyLp = matchWrap();
        ramBodyLp.topMargin = dp(1);
        mMemBig = textView("--", COLOR_TEXT, 23f, true);
        ramBody.addView(mMemBig, wrapWrap());
        mMemPct = textView("--%", COLOR_RAM, 16f, true);
        mMemPct.setGravity(Gravity.END);
        ramBody.addView(mMemPct, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ramCard.addView(ramBody, ramBodyLp);

        mMemAvail = textView("可用 --", COLOR_SUB, 10f, false);
        ramCard.addView(mMemAvail, wrapWrap());

        mSparkMem = new SparkView(this);
        LinearLayout.LayoutParams ramSparkLp = matchWrap();
        ramSparkLp.height = dp(36);
        ramSparkLp.topMargin = dp(4);
        ramCard.addView(mSparkMem, ramSparkLp);
        root.addView(ramCard, spaced(0, 8));

        // Network card
        LinearLayout netCard = card();
        LinearLayout netHeader = new LinearLayout(this);
        netHeader.setOrientation(LinearLayout.HORIZONTAL);
        netHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView netTitle = textView("网络", COLOR_NET_DOWN, 13f, true);
        mNetType = textView("--", COLOR_SUB, 10f, false);
        mNetType.setGravity(Gravity.END);
        netHeader.addView(netTitle, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        netHeader.addView(mNetType, wrapWrap());
        netCard.addView(netHeader, matchWrap());

        LinearLayout netBody = new LinearLayout(this);
        netBody.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams netBodyLp = matchWrap();
        netBodyLp.topMargin = dp(2);
        LinearLayout downCol = new LinearLayout(this);
        downCol.setOrientation(LinearLayout.VERTICAL);
        TextView downLabel = textView("下载", COLOR_SUB, 9.5f, false);
        mNetDown = textView("-- KB/s", COLOR_NET_DOWN, 18f, true);
        downCol.addView(downLabel);
        downCol.addView(mNetDown);
        netBody.addView(downCol, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout upCol = new LinearLayout(this);
        upCol.setOrientation(LinearLayout.VERTICAL);
        TextView upLabel = textView("上传", COLOR_SUB, 9.5f, false);
        mNetUp = textView("-- KB/s", COLOR_NET_UP, 18f, true);
        upCol.addView(upLabel);
        upCol.addView(mNetUp);
        netBody.addView(upCol, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        netCard.addView(netBody, netBodyLp);

        mSparkNet = new SparkView(this);
        LinearLayout.LayoutParams netSparkLp = matchWrap();
        netSparkLp.height = dp(36);
        netSparkLp.topMargin = dp(3);
        netCard.addView(mSparkNet, netSparkLp);
        root.addView(netCard, spaced(0, 8));

        // Battery + Storage row
        LinearLayout bottomRow = new LinearLayout(this);
        bottomRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams bottomLp = matchWrap();
        bottomLp.bottomMargin = dp(4);

        LinearLayout batteryCard = card();
        LinearLayout.LayoutParams batteryLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        batteryLp.rightMargin = dp(4);
        LinearLayout batteryHeader = new LinearLayout(this);
        batteryHeader.setOrientation(LinearLayout.HORIZONTAL);
        batteryHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView batteryTitle = textView("电池", COLOR_BATTERY, 13f, true);
        mBatteryTemp = textView("--°C", COLOR_SUB, 10f, false);
        mBatteryTemp.setGravity(Gravity.END);
        batteryHeader.addView(batteryTitle, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        batteryHeader.addView(mBatteryTemp, wrapWrap());
        batteryCard.addView(batteryHeader, matchWrap());

        LinearLayout batteryBody = new LinearLayout(this);
        batteryBody.setOrientation(LinearLayout.HORIZONTAL);
        batteryBody.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams batteryBodyLp = matchWrap();
        batteryBodyLp.topMargin = dp(1);
        mBatteryPct = textView("--%", COLOR_TEXT, 23f, true);
        batteryBody.addView(mBatteryPct, wrapWrap());
        mBatteryState = textView("--", COLOR_SUB, 10.5f, false);
        mBatteryState.setGravity(Gravity.END);
        batteryBody.addView(mBatteryState, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        batteryCard.addView(batteryBody, batteryBodyLp);

        mMeterBattery = new MeterView(this);
        LinearLayout.LayoutParams battMeterLp = matchWrap();
        battMeterLp.height = dp(7);
        battMeterLp.topMargin = dp(5);
        batteryCard.addView(mMeterBattery, battMeterLp);

        mBatteryInfo = textView("电压 -- V", COLOR_SUB, 9.5f, false);
        LinearLayout.LayoutParams battInfoLp = wrapWrap();
        battInfoLp.topMargin = dp(5);
        batteryCard.addView(mBatteryInfo, battInfoLp);
        bottomRow.addView(batteryCard, batteryLp);

        LinearLayout storageCard = card();
        LinearLayout.LayoutParams storageLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        storageLp.leftMargin = dp(4);
        LinearLayout storageHeader = new LinearLayout(this);
        storageHeader.setOrientation(LinearLayout.HORIZONTAL);
        storageHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView storageTitle = textView("存储", COLOR_STORAGE, 13f, true);
        mStorageTotal = textView("共 --", COLOR_SUB, 10f, false);
        mStorageTotal.setGravity(Gravity.END);
        storageHeader.addView(storageTitle, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        storageHeader.addView(mStorageTotal, wrapWrap());
        storageCard.addView(storageHeader, matchWrap());

        LinearLayout storageBody = new LinearLayout(this);
        storageBody.setOrientation(LinearLayout.HORIZONTAL);
        storageBody.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams storageBodyLp = matchWrap();
        storageBodyLp.topMargin = dp(1);
        mStoragePct = textView("--%", COLOR_TEXT, 23f, true);
        storageBody.addView(mStoragePct, wrapWrap());
        mStorageAvail = textView("可用 --", COLOR_SUB, 10.5f, false);
        mStorageAvail.setGravity(Gravity.END);
        storageBody.addView(mStorageAvail, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        storageCard.addView(storageBody, storageBodyLp);

        mMeterStorage = new MeterView(this);
        LinearLayout.LayoutParams storageMeterLp = matchWrap();
        storageMeterLp.height = dp(7);
        storageMeterLp.topMargin = dp(5);
        storageCard.addView(mMeterStorage, storageMeterLp);

        mStorageInfo = textView("已用 --", COLOR_SUB, 9.5f, false);
        LinearLayout.LayoutParams storageInfoLp = wrapWrap();
        storageInfoLp.topMargin = dp(5);
        storageCard.addView(mStorageInfo, storageInfoLp);
        bottomRow.addView(storageCard, storageLp);
        root.addView(bottomRow, bottomLp);

        mFooter = textView("运行时间 --", COLOR_DIM, 9.5f, false);
        mFooter.setGravity(Gravity.CENTER);
        root.addView(mFooter, spaced(2, 4));

        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    private static void push(float[] arr, float value) {
        for (int i = 0; i < arr.length - 1; i++) {
            arr[i] = arr[i + 1];
        }
        arr[arr.length - 1] = value;
    }

    private void updateUi() {
        if (mSampler == null) return;
        StatusSampler.Sample s = mSampler.sample();
        mClock.setText(mTimeFormat.format(new Date()));

        // CPU
        mCpuPct.setText(String.format(Locale.US, "%.0f%%", s.cpuPercent));
        mCpuHeadRight.setText(s.coreCount + " 核 · "
                + (s.tempC > 0 ? String.format(Locale.US, "%.0f°C", s.tempC) : "--°C"));
        long curMhz = s.curFreqKHz / 1000;
        long maxMhz = s.maxFreqKHz / 1000;
        mCpuFreq.setText("当前 " + (curMhz > 0 ? curMhz + " MHz" : "-- MHz")
                + " · 最高 " + (maxMhz > 0 ? maxMhz + " MHz" : "-- MHz"));
        mCpuLoad.setText(String.format(Locale.US, "负载 %.2f / %.2f / %.2f",
                s.load1, s.load5, s.load15));
        push(mCpuHist, s.cpuPercent);
        mSparkCpu.setSeries(mCpuHist, null, COLOR_CPU, COLOR_CPU, true, 100f);
        mCoreBars.setValues(s.corePercent);

        // Memory
        long totalBytes = s.memTotalKb * 1024L;
        long availBytes = s.memAvailKb * 1024L;
        long usedBytes = Math.max(0L, totalBytes - availBytes);
        mMemBig.setText(formatBytes(usedBytes));
        mMemPct.setText(String.format(Locale.US, "%.0f%%", s.memPercent));
        mMemHeadRight.setText("总容量 " + formatBytes(totalBytes));
        mMemAvail.setText("可用 " + formatBytes(availBytes) + " · 已用 "
                + formatBytes(usedBytes));
        push(mRamHist, s.memPercent);
        mSparkMem.setSeries(mRamHist, null, COLOR_RAM, COLOR_RAM, true, 100f);

        // Network
        mNetType.setText(s.netType);
        mNetDown.setText(formatSpeed(s.rxKBps));
        mNetUp.setText(formatSpeed(s.txKBps));
        push(mRxHist, s.rxKBps);
        push(mTxHist, s.txKBps);
        mSparkNet.setSeries(mRxHist, mTxHist, COLOR_NET_DOWN, COLOR_NET_UP, true, 0f);

        // Battery
        boolean charging = s.batteryStatus == BatteryManager.BATTERY_STATUS_CHARGING;
        boolean full = s.batteryStatus == BatteryManager.BATTERY_STATUS_FULL;
        if (s.batteryLevel >= 0) {
            mBatteryPct.setText(s.batteryLevel + "%");
            int meterColor = s.batteryLevel <= 15 ? COLOR_RED : (charging || full ? COLOR_GREEN : COLOR_BATTERY);
            mMeterBattery.setValue(s.batteryLevel / 100f, meterColor);
        } else {
            mBatteryPct.setText("--%");
            mMeterBattery.setValue(0f, COLOR_BATTERY);
        }
        mBatteryTemp.setText(s.batteryTempTenths != 0
                ? String.format(Locale.US, "%.1f°C", s.batteryTempTenths / 10f) : "--°C");
        if (charging) {
            mBatteryState.setText("充电中");
            mBatteryState.setTextColor(COLOR_GREEN);
        } else if (full) {
            mBatteryState.setText("已充满");
            mBatteryState.setTextColor(COLOR_GREEN);
        } else if (s.batteryStatus == BatteryManager.BATTERY_STATUS_DISCHARGING) {
            mBatteryState.setText("放电中");
            mBatteryState.setTextColor(COLOR_SUB);
        } else if (s.batteryStatus == BatteryManager.BATTERY_STATUS_NOT_CHARGING) {
            mBatteryState.setText("未充电");
            mBatteryState.setTextColor(COLOR_SUB);
        } else {
            mBatteryState.setText("--");
            mBatteryState.setTextColor(COLOR_SUB);
        }
        mBatteryInfo.setText(s.batteryVoltageMv > 0
                ? String.format(Locale.US, "电压 %.2f V", s.batteryVoltageMv / 1000f)
                : "电压 -- V");

        // Storage
        mStoragePct.setText(String.format(Locale.US, "%.0f%%", s.storagePercent));
        mStorageTotal.setText("共 " + formatBytes(s.storageTotalBytes));
        mStorageAvail.setText("可用 " + formatBytes(s.storageAvailBytes));
        mStorageInfo.setText("已用 " + formatBytes(Math.max(0L,
                s.storageTotalBytes - s.storageAvailBytes)));
        mMeterStorage.setValue(s.storagePercent / 100f, COLOR_STORAGE);

        // Footer
        mFooter.setText("运行时间 " + formatUptime(s.uptimeMs) + " · 每秒刷新");
    }

    private static String formatBytes(long bytes) {
        if (bytes < 0) bytes = 0;
        double gb = bytes / 1073741824.0;
        if (gb >= 1.0) {
            return String.format(Locale.US, "%.2f GB", gb);
        }
        double mb = bytes / 1048576.0;
        if (mb >= 10.0) {
            return String.format(Locale.US, "%.0f MB", mb);
        }
        if (mb >= 1.0) {
            return String.format(Locale.US, "%.1f MB", mb);
        }
        double kb = bytes / 1024.0;
        return String.format(Locale.US, "%.0f KB", kb);
    }

    private static String formatSpeed(float kbPerSec) {
        if (kbPerSec < 0f) kbPerSec = 0f;
        if (kbPerSec >= 1024f) {
            return String.format(Locale.US, "%.2f MB/s", kbPerSec / 1024f);
        }
        if (kbPerSec >= 100f) {
            return String.format(Locale.US, "%.0f KB/s", kbPerSec);
        }
        return String.format(Locale.US, "%.1f KB/s", kbPerSec);
    }

    private static String formatUptime(long ms) {
        long sec = Math.max(0L, ms / 1000L);
        long days = sec / 86400L;
        long h = (sec % 86400L) / 3600L;
        long m = (sec % 3600L) / 60L;
        long s = sec % 60L;
        if (days > 0) {
            return String.format(Locale.US, "%d 天 %02d:%02d:%02d", days, h, m, s);
        }
        return String.format(Locale.US, "%02d:%02d:%02d", h, m, s);
    }
}
