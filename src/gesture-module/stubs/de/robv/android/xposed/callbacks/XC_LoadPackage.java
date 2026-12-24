package de.robv.android.xposed.callbacks;
import android.content.pm.ApplicationInfo;
public class XC_LoadPackage {
    public static final class LoadPackageParam {
        public ApplicationInfo appInfo;
        public ClassLoader classLoader;
        public boolean isFirstApplication;
        public String packageName;
        public String processName;
    }
}
