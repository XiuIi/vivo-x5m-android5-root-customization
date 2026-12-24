package dev.legacy.android.phonemonitor;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.TrafficStats;
import android.os.BatteryManager;
import android.os.Environment;
import android.os.StatFs;
import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.Locale;

public class StatusSampler {
    public static class Sample {
        public float cpuPercent;
        public float[] corePercent = new float[8];
        public int coreCount = 8;
        public long curFreqKHz;
        public long maxFreqKHz;
        public float load1;
        public float load5;
        public float load15;
        public float tempC;
        public long memTotalKb;
        public long memAvailKb;
        public float memPercent;
        public long storageTotalBytes;
        public long storageAvailBytes;
        public float storagePercent;
        public int batteryLevel = -1;
        public int batteryTempTenths = 0;
        public int batteryStatus = 0;
        public int batteryVoltageMv = 0;
        public float rxKBps;
        public float txKBps;
        public String netType = "无网络";
        public long uptimeMs;
    }

    private final Context mContext;
    private int mCoreCount = 8;
    private long mPrevCpuTotal = 0;
    private long mPrevCpuIdle = 0;
    private long[] mPrevCoreTotal;
    private long[] mPrevCoreIdle;
    private long mPrevRx = 0;
    private long mPrevTx = 0;
    private long mPrevNetTime = 0;

    private int mBatteryLevel = -1;
    private int mBatteryTempTenths = 0;
    private int mBatteryStatus = BatteryManager.BATTERY_STATUS_UNKNOWN;
    private int mBatteryVoltageMv = 0;

    public StatusSampler(Context context) {
        mContext = context.getApplicationContext();
        mCoreCount = detectCoreCount();
        mPrevCoreTotal = new long[mCoreCount];
        mPrevCoreIdle = new long[mCoreCount];
        prime();
    }

    public int getCoreCount() {
        return mCoreCount;
    }

    private int detectCoreCount() {
        int count = 0;
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader("/proc/cpuinfo"));
            String line;
            while ((line = br.readLine()) != null) {
                if (line.startsWith("processor")) count++;
            }
        } catch (Throwable ignored) {
        } finally {
            closeQuietly(br);
        }
        if (count <= 0) count = 8;
        if (count > 32) count = 32;
        return count;
    }

    public void updateBattery(Intent intent) {
        if (intent == null) return;
        int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        if (level >= 0 && scale > 0) {
            mBatteryLevel = Math.round(level * 100f / scale);
        }
        mBatteryTempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, mBatteryTempTenths);
        mBatteryStatus = intent.getIntExtra(BatteryManager.EXTRA_STATUS, mBatteryStatus);
        mBatteryVoltageMv = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, mBatteryVoltageMv);
    }

    private void prime() {
        long[] totals = new long[mCoreCount + 1];
        long[] idles = new long[mCoreCount + 1];
        readCpuStat(totals, idles);
        mPrevCpuTotal = totals[0];
        mPrevCpuIdle = idles[0];
        for (int i = 0; i < mCoreCount; i++) {
            mPrevCoreTotal[i] = totals[i + 1];
            mPrevCoreIdle[i] = idles[i + 1];
        }
        mPrevRx = safeTraffic(TrafficStats.getTotalRxBytes());
        mPrevTx = safeTraffic(TrafficStats.getTotalTxBytes());
        mPrevNetTime = SystemClock.elapsedRealtime();
    }

    private static long safeTraffic(long v) {
        return v < 0 ? 0 : v;
    }

    public Sample sample() {
        Sample s = new Sample();
        s.coreCount = mCoreCount;
        s.corePercent = new float[mCoreCount];

        long[] totals = new long[mCoreCount + 1];
        long[] idles = new long[mCoreCount + 1];
        if (readCpuStat(totals, idles)) {
            long dt = totals[0] - mPrevCpuTotal;
            long di = idles[0] - mPrevCpuIdle;
            s.cpuPercent = calcPercent(dt, di, mPrevCpuTotal > 0);
            mPrevCpuTotal = totals[0];
            mPrevCpuIdle = idles[0];
            for (int i = 0; i < mCoreCount; i++) {
                long ct = totals[i + 1] - mPrevCoreTotal[i];
                long ci = idles[i + 1] - mPrevCoreIdle[i];
                s.corePercent[i] = calcPercent(ct, ci, totals[i + 1] > 0);
                mPrevCoreTotal[i] = totals[i + 1];
                mPrevCoreIdle[i] = idles[i + 1];
            }
        }

        readCpuFreq(s);
        readLoadAvg(s);
        s.tempC = readCpuTempC();
        readMemory(s);
        readStorage(s);
        readNetwork(s);
        s.batteryLevel = mBatteryLevel;
        s.batteryTempTenths = mBatteryTempTenths;
        s.batteryStatus = mBatteryStatus;
        s.batteryVoltageMv = mBatteryVoltageMv;
        s.uptimeMs = SystemClock.elapsedRealtime();
        if (s.tempC <= 0f && mBatteryTempTenths > 0) {
            s.tempC = mBatteryTempTenths / 10f;
        }
        return s;
    }

    private static float calcPercent(long deltaTotal, long deltaIdle, boolean hadPrev) {
        if (!hadPrev || deltaTotal <= 0) return 0f;
        double busy = (double) (deltaTotal - deltaIdle);
        double p = busy * 100.0 / deltaTotal;
        if (p < 0) p = 0;
        if (p > 100) p = 100;
        return (float) p;
    }

    private boolean readCpuStat(long[] totals, long[] idles) {
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader("/proc/stat"));
            String line;
            boolean gotAgg = false;
            while ((line = br.readLine()) != null) {
                if (!line.startsWith("cpu")) {
                    if (line.startsWith("intr") || line.startsWith("ctxt")) break;
                    continue;
                }
                String[] parts = line.trim().split("\\s+");
                if (parts.length < 5) continue;
                long total = 0;
                long idle = 0;
                int maxField = Math.min(parts.length - 1, 8);
                for (int i = 1; i <= maxField; i++) {
                    long v = parseLong(parts[i]);
                    total += v;
                    if (i == 4 || i == 5) idle += v;
                }
                if ("cpu".equals(parts[0])) {
                    totals[0] = total;
                    idles[0] = idle;
                    gotAgg = true;
                } else {
                    try {
                        int idx = Integer.parseInt(parts[0].substring(3));
                        if (idx >= 0 && idx < mCoreCount) {
                            totals[idx + 1] = total;
                            idles[idx + 1] = idle;
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
            return gotAgg;
        } catch (Throwable t) {
            return false;
        } finally {
            closeQuietly(br);
        }
    }

    private void readCpuFreq(Sample s) {
        long sum = 0;
        int count = 0;
        long max = 0;
        for (int i = 0; i < mCoreCount; i++) {
            long cur = readLongFile("/sys/devices/system/cpu/cpu" + i + "/cpufreq/scaling_cur_freq");
            long maxFreq = readLongFile("/sys/devices/system/cpu/cpu" + i + "/cpufreq/cpuinfo_max_freq");
            if (cur > 0) {
                sum += cur;
                count++;
            }
            if (maxFreq > max) max = maxFreq;
        }
        s.curFreqKHz = count > 0 ? sum / count : 0;
        s.maxFreqKHz = max;
    }

    private void readLoadAvg(Sample s) {
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader("/proc/loadavg"));
            String line = br.readLine();
            if (line != null) {
                String[] p = line.trim().split("\\s+");
                if (p.length >= 3) {
                    s.load1 = parseFloat(p[0]);
                    s.load5 = parseFloat(p[1]);
                    s.load15 = parseFloat(p[2]);
                }
            }
        } catch (Throwable ignored) {
        } finally {
            closeQuietly(br);
        }
    }

    private float readCpuTempC() {
        float max = -1f;
        try {
            File thermal = new File("/sys/class/thermal");
            File[] zones = thermal.listFiles();
            if (zones != null) {
                for (File zone : zones) {
                    String name = zone.getName();
                    if (!name.startsWith("thermal_zone")) continue;
                    String type = readTextFile(new File(zone, "type"));
                    if (type == null) continue;
                    String lower = type.toLowerCase(Locale.US);
                    if (lower.contains("battery") || lower.contains("bms")) continue;
                    long raw = readLongFile(new File(zone, "temp").getAbsolutePath());
                    if (raw == Long.MIN_VALUE) continue;
                    float c;
                    if (raw > 1000) c = raw / 1000f;
                    else if (raw > 200) c = raw / 10f;
                    else c = raw;
                    if (c > 0 && c < 150 && c > max) max = c;
                }
            }
        } catch (Throwable ignored) {
        }
        return max > 0 ? max : 0f;
    }

    private void readMemory(Sample s) {
        long total = 0;
        long avail = -1;
        long free = 0;
        long buffers = 0;
        long cached = 0;
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader("/proc/meminfo"));
            String line;
            while ((line = br.readLine()) != null) {
                String[] p = line.trim().split("\\s+");
                if (p.length < 2) continue;
                long kb = parseLong(p[1]);
                if ("MemTotal:".equals(p[0])) total = kb;
                else if ("MemAvailable:".equals(p[0])) avail = kb;
                else if ("MemFree:".equals(p[0])) free = kb;
                else if ("Buffers:".equals(p[0])) buffers = kb;
                else if ("Cached:".equals(p[0])) cached = kb;
            }
        } catch (Throwable ignored) {
        } finally {
            closeQuietly(br);
        }
        if (avail < 0) avail = free + buffers + cached;
        if (avail > total) avail = total;
        s.memTotalKb = total;
        s.memAvailKb = avail;
        s.memPercent = total > 0 ? (float) ((total - avail) * 100.0 / total) : 0f;
    }

    private void readStorage(Sample s) {
        try {
            long total = 0;
            long avail = 0;
            try {
                File ext = Environment.getExternalStorageDirectory();
                if (ext != null) {
                    StatFs stat = new StatFs(ext.getPath());
                    total = (long) stat.getBlockCount() * stat.getBlockSize();
                    avail = (long) stat.getAvailableBlocks() * stat.getBlockSize();
                }
            } catch (Throwable ignored) {
                total = 0;
                avail = 0;
            }
            if (total <= 0) {
                StatFs stat = new StatFs(Environment.getDataDirectory().getPath());
                total = (long) stat.getBlockCount() * stat.getBlockSize();
                avail = (long) stat.getAvailableBlocks() * stat.getBlockSize();
            }
            s.storageTotalBytes = total;
            s.storageAvailBytes = avail;
            s.storagePercent = total > 0 ? (float) ((total - avail) * 100.0 / total) : 0f;
        } catch (Throwable ignored) {
        }
    }

    private void readNetwork(Sample s) {
        long now = SystemClock.elapsedRealtime();
        long rx = safeTraffic(TrafficStats.getTotalRxBytes());
        long tx = safeTraffic(TrafficStats.getTotalTxBytes());
        long dt = now - mPrevNetTime;
        if (dt > 0 && mPrevRx > 0 && rx >= mPrevRx) {
            s.rxKBps = (float) ((rx - mPrevRx) * 1000.0 / dt / 1024.0);
        }
        if (dt > 0 && mPrevTx > 0 && tx >= mPrevTx) {
            s.txKBps = (float) ((tx - mPrevTx) * 1000.0 / dt / 1024.0);
        }
        mPrevRx = rx;
        mPrevTx = tx;
        mPrevNetTime = now;
        s.netType = readNetType();
    }

    private String readNetType() {
        try {
            ConnectivityManager cm = (ConnectivityManager)
                    mContext.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return "无网络";
            NetworkInfo info = cm.getActiveNetworkInfo();
            if (info == null || !info.isConnected()) return "无网络";
            int type = info.getType();
            if (type == ConnectivityManager.TYPE_WIFI) return "WLAN";
            if (type == ConnectivityManager.TYPE_MOBILE) return "移动网络";
            if (type == ConnectivityManager.TYPE_ETHERNET) return "以太网";
            return "其他网络";
        } catch (Throwable t) {
            return "未知";
        }
    }

    private static long readLongFile(String path) {
        String text = readTextFile(new File(path));
        if (text == null) return Long.MIN_VALUE;
        try {
            return Long.parseLong(text.trim());
        } catch (Throwable t) {
            return Long.MIN_VALUE;
        }
    }

    private static String readTextFile(File file) {
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader(file));
            return br.readLine();
        } catch (Throwable t) {
            return null;
        } finally {
            closeQuietly(br);
        }
    }

    private static long parseLong(String s) {
        try {
            return Long.parseLong(s);
        } catch (Throwable t) {
            return 0;
        }
    }

    private static float parseFloat(String s) {
        try {
            return Float.parseFloat(s);
        } catch (Throwable t) {
            return 0f;
        }
    }

    private static void closeQuietly(BufferedReader br) {
        if (br != null) {
            try {
                br.close();
            } catch (Throwable ignored) {
            }
        }
    }
}
