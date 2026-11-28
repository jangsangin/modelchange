package com.leseraphim.launcher;

import java.util.List;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XSharedPreferences;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * ColorOS 시스템 홈 앱(com.android.launcher 17.5.x) 후킹.
 * 설정 값은 런처 프로세스가 시작될 때 한 번 읽음 → 바꾼 뒤에는 런처를 재시작해야 적용됨.
 */
public class MainHook implements IXposedHookLoadPackage {
    private static final String TAG = "LeSeraphimLauncher: ";

    // 순정 런처가 잠금 해제 애니메이션을 끌 때 읽는 시스템 속성 (런처 자체 분기 사용)
    private static final String PROP_DISABLE_UNLOCK = "debug.launcher.disable_unlock_animation";
    private static final String CLS_EXT_BLACKLIST =
            "com.android.launcher3.anim.floatingdrawable.ExtentedDrawableBlackList";

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (!Prefs.LAUNCHER_PKG.equals(lpparam.packageName)) return;

        XSharedPreferences prefs = new XSharedPreferences(Prefs.MODULE_PKG, Prefs.FILE);
        prefs.reload();
        final boolean disableUnlock = prefs.getBoolean(Prefs.DISABLE_UNLOCK_ANIM, false);
        final boolean layerFix = prefs.getBoolean(Prefs.LAYER_ANIM_FIX, false);
        log("loaded, unlockOff=" + disableUnlock + ", layerFix=" + layerFix
                + ", prefsReadable=" + prefs.getFile().canRead());

        if (disableUnlock) hookUnlockAnim(lpparam.classLoader);
        if (layerFix) hookLayerFix(lpparam.classLoader);
    }

    /** 등장 애니메이션 끄기: 런처가 확인하는 속성을 참으로 돌려줌 */
    private void hookUnlockAnim(ClassLoader cl) {
        try {
            XposedHelpers.findAndHookMethod("android.os.SystemProperties", cl,
                    "getBoolean", String.class, boolean.class, new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            if (PROP_DISABLE_UNLOCK.equals(param.args[0])) param.setResult(true);
                        }
                    });
            log("unlock anim hook ok");
        } catch (Throwable t) {
            log("unlock anim hook failed: " + t);
        }
    }

    /** 레이어 애니메이션 수정: 가장자리 확장 제외 앱 목록을 비움 */
    private void hookLayerFix(ClassLoader cl) {
        try {
            Class<?> c = XposedHelpers.findClass(CLS_EXT_BLACKLIST, cl);
            // 1) 정적 목록 자체를 비움 (호출부가 인라인돼도 적용됨)
            Object list = XposedHelpers.getStaticObjectField(c, "PKG_ICON_DISABLE");
            if (list instanceof List) ((List<?>) list).clear();
            // 2) 게터도 빈 목록을 돌려주게 함
            XposedHelpers.findAndHookMethod(c, "getPKG_ICON_DISABLE", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    Object r = param.getResult();
                    if (r instanceof List) ((List<?>) r).clear();
                }
            });
            log("layer fix hook ok");
        } catch (Throwable t) {
            log("layer fix hook failed: " + t);
        }
    }

    private static void log(String s) {
        XposedBridge.log(TAG + s);
    }
}
