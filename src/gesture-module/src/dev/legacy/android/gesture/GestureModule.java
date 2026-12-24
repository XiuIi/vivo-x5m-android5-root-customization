package dev.legacy.android.gesture;

import android.util.Log;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class GestureModule implements IXposedHookLoadPackage {
    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) throws Throwable {
        if (!"com.android.systemui".equals(lpparam.packageName)) {
            return;
        }
        try {
            XposedBridge.log("LegacyGesture: loading SystemUI hooks");
            Log.i(TopControlCenter.TAG, "handleLoadPackage package=" + lpparam.packageName + " process=" + lpparam.processName);
            TopControlCenter.install(lpparam.classLoader);
            AppListOverlay.installHooks(lpparam.classLoader);
            EdgeBackOverlay.installHooks(lpparam.classLoader);
        } catch (Throwable t) {
            XposedBridge.log(t);
            Log.e(TopControlCenter.TAG, "install failed", t);
        }
    }
}
