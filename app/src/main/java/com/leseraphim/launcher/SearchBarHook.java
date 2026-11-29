package com.leseraphim.launcher;

import android.app.Activity;
import android.app.ActivityManager;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.View;

import java.lang.ref.WeakReference;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * 하단 검색창(Google 검색 위젯) 관련 기능.
 *
 * 1) 길게 눌러 나오는 메뉴: 순정 국내판은 두 항목 모두 브라우저(com.heytap.browser)의 하단 검색창 설정을 엶.
 *    - "모양 사용자 지정" → Google 검색 위젯 꾸미기 화면 (순정 해외판 설정 화면과 같은 위젯 설정 열기 방식)
 *    - "검색 설정"        → Google 앱의 검색 설정 화면
 * 2) 열기/닫기 애니메이션: 순정은 하단 검색창에서 연 화면을 닫을 때 일부러 대상 뷰를 비워
 *    ("bottom search QSB lightweight close") 그냥 사라지게 함. Google 화면을 닫을 때(뒤로 가기·홈 제스처)
 *    하단 검색창을 대상으로 돌려줘 검색창으로 줄어들며 들어가게 함.
 */
final class SearchBarHook {
    private SearchBarHook() {}

    private static final String TAG = "LeSeraphimLauncher: ";
    private static final String GOOGLE_PKG = "com.google.android.googlequicksearchbox";
    private static final String CLS_CONTAINER = "com.android.launcher.bottomsearch.BottomSearchBoxContainerView";
    private static final String CLS_SHORTCUT = "com.android.launcher3.popup.OplusBaseSystemShortcut$";
    private static final String CLS_POPUP_MANAGER = "com.android.launcher3.popup.PopupMenuManager";
    /** 순정 해외판 설정 화면과 같은 요청 코드 */
    private static final int REQUEST_CUSTOMIZE = 13;

    // ───────────── 1. 길게 누르기 메뉴 ─────────────
    static void hookMenu(ClassLoader cl) {
        hookMenuItem(cl, "CustomizeSearchBoxAppearance", true);
        hookMenuItem(cl, "CustomizeSearchBoxAppearanceSetting", false);
    }

    private static void hookMenuItem(ClassLoader cl, String name, boolean customize) {
        try {
            Class<?> shortcut = XposedHelpers.findClass(CLS_SHORTCUT + name, cl);
            XposedHelpers.findAndHookMethod(shortcut, "onClick", View.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        Object target = XposedHelpers.getObjectField(param.thisObject, "mTarget");
                        Object info = XposedHelpers.getObjectField(param.thisObject, "mItemInfo");
                        if (!(target instanceof Activity) || info == null) return;
                        ComponentName cn = (ComponentName) XposedHelpers.callMethod(info, "getTargetComponent");
                        log("search bar: menu " + name + " widget=" + cn);
                        if (cn == null || !GOOGLE_PKG.equals(cn.getPackageName())) return; // Google 위젯이 아니면 순정
                        Activity launcher = (Activity) target;
                        int id = XposedHelpers.getIntField(info, "appWidgetId");
                        boolean ok = customize ? openCustomize(launcher, id) || openSettings(launcher)
                                : openSettings(launcher) || openCustomize(launcher, id);
                        if (!ok) return; // 아무것도 못 열면 순정
                        closePopup(cl);
                        param.setResult(null);
                    } catch (Throwable t) {
                        log("search bar: menu " + name + " failed " + t);
                    }
                }
            });
            log("search bar menu hook ok: " + name);
        } catch (Throwable t) {
            log("search bar menu hook failed: " + name + " " + t);
        }
    }

    /** Google 검색 위젯의 꾸미기(위젯 설정) 화면 */
    private static boolean openCustomize(Activity launcher, int id) {
        if (id == -1) return false;
        try {
            AppWidgetProviderInfo pi = AppWidgetManager.getInstance(launcher).getAppWidgetInfo(id);
            log("search bar: widget " + id + " configure=" + (pi == null ? "no info" : pi.configure));
            if (pi == null || pi.configure == null) return false;
            AppWidgetHost host = (AppWidgetHost) XposedHelpers.callMethod(launcher, "getAppWidgetHost");
            host.startAppWidgetConfigureActivityForResult(launcher, id, Intent.FLAG_ACTIVITY_NEW_TASK,
                    REQUEST_CUSTOMIZE, (Bundle) null);
            log("search bar: opened Google customize");
            return true;
        } catch (Throwable t) {
            log("search bar: Google customize failed " + t);
            return false;
        }
    }

    /** Google 앱의 검색 설정 화면 */
    private static boolean openSettings(Activity launcher) {
        Intent[] candidates = {
                new Intent("android.search.action.SEARCH_SETTINGS").setPackage(GOOGLE_PKG),
                new Intent("android.search.action.WEB_SEARCH_SETTINGS").setPackage(GOOGLE_PKG),
        };
        PackageManager pm = launcher.getPackageManager();
        for (Intent i : candidates) {
            try {
                if (pm.resolveActivity(i, 0) == null) continue;
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                launcher.startActivity(i);
                log("search bar: opened Google settings via " + i.getAction());
                return true;
            } catch (Throwable t) {
                log("search bar: Google settings " + i.getAction() + " failed " + t);
            }
        }
        log("search bar: no Google settings screen found");
        return false;
    }

    private static void closePopup(ClassLoader cl) {
        try {
            XposedHelpers.callStaticMethod(XposedHelpers.findClass(CLS_POPUP_MANAGER, cl), "closeOpenContainerCompat");
        } catch (Throwable ignored) {
        }
    }

    // ───────────── 2. 열기/닫기 애니메이션 ─────────────
    private static volatile WeakReference<View> sContainer = new WeakReference<>(null);
    private static final Set<Class<?>> sSwipeHooked = Collections.newSetFromMap(new WeakHashMap<>());

    static void hookAnimation(ClassLoader cl) {
        // 하단 검색창 컨테이너 기억
        try {
            XC_MethodHook remember = new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    sContainer = new WeakReference<>((View) param.thisObject);
                }
            };
            XposedBridge.hookAllConstructors(XposedHelpers.findClass(CLS_CONTAINER, cl), remember);
            XposedBridge.hookAllMethods(XposedHelpers.findClass(CLS_CONTAINER, cl), "setSearchBoxWidgetView", remember);
        } catch (Throwable t) {
            log("search bar anim: container hook failed " + t);
            return;
        }

        // 뒤로 가기로 닫을 때 (패키지 이름으로 찾음)
        try {
            XposedBridge.hookAllMethods(XposedHelpers.findClass("com.android.launcher.Launcher", cl),
                    "getFirstMatchForAppClose", new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            if (param.getResult() != null) return;
                            for (Object a : param.args) {
                                if (GOOGLE_PKG.equals(a)) {
                                    View v = barView();
                                    if (v != null) {
                                        param.setResult(v);
                                        logLimited("closeMatch", "search bar anim: close -> search bar");
                                    }
                                    return;
                                }
                            }
                        }
                    });
        } catch (Throwable t) {
            log("search bar anim: close match hook failed " + t);
        }

        // 닫기 애니메이션 대상 (실행 중인 작업 정보로 찾음)
        try {
            XposedBridge.hookAllMethods(XposedHelpers.findClass("com.android.launcher3.QuickstepTransitionManager", cl),
                    "findLauncherView", new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            if (param.getResult() != null || param.args.length == 0) return;
                            if (!isGoogleTarget(param.args[0])) return;
                            View v = barView();
                            if (v != null) {
                                param.setResult(v);
                                logLimited("launcherView", "search bar anim: launcher view -> search bar");
                            }
                        }
                    });
        } catch (Throwable t) {
            log("search bar anim: findLauncherView hook failed " + t);
        }

        // 홈 제스처로 닫을 때: 제스처 처리 클래스는 버전마다 이름이 바뀌어서,
        // 실제로 만들어질 때 (ArrayList, TaskView) -> View 메서드를 찾아 한 번만 후킹
        try {
            Class<?> base = XposedHelpers.findClass("com.oplus.quickstep.gesture.c", cl);
            Class<?> taskView = XposedHelpers.findClass("com.android.quickstep.views.c", cl);
            XposedBridge.hookAllConstructors(base, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    hookSwipeClass(param.thisObject.getClass(), taskView);
                }
            });
        } catch (Throwable t) {
            log("search bar anim: swipe hook failed " + t);
        }
        log("search bar animation hook ok");
    }

    private static void hookSwipeClass(Class<?> cls, Class<?> taskView) {
        synchronized (sSwipeHooked) {
            if (!sSwipeHooked.add(cls)) return;
        }
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                Class<?>[] p = m.getParameterTypes();
                if (m.getReturnType() != View.class || p.length != 2
                        || p[0] != java.util.ArrayList.class || p[1] != taskView) continue;
                if (java.lang.reflect.Modifier.isAbstract(m.getModifiers())) continue;
                hookSwipeMethod(m);
            }
        }
    }

    private static final Set<Member> sSwipeMethods = Collections.newSetFromMap(new WeakHashMap<>());

    private static void hookSwipeMethod(Method m) {
        synchronized (sSwipeMethods) {
            if (!sSwipeMethods.add(m)) return;
        }
        XposedBridge.hookMethod(m, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (param.getResult() != null || param.args[1] == null) return;
                try {
                    Object task = XposedHelpers.callMethod(param.args[1], "getTask");
                    Object key = task == null ? null : XposedHelpers.getObjectField(task, "key");
                    ComponentName cn = key == null ? null : (ComponentName) XposedHelpers.callMethod(key, "getComponent");
                    if (cn == null || !GOOGLE_PKG.equals(cn.getPackageName())) return;
                    View v = barView();
                    if (v != null) {
                        param.setResult(v);
                        logLimited("swipe", "search bar anim: swipe home -> search bar");
                    }
                } catch (Throwable t) {
                    logLimited("swipeErr", "search bar anim: swipe target failed " + t);
                }
            }
        });
        log("search bar anim: hooked swipe " + m.getDeclaringClass().getName() + "." + m.getName());
    }

    /** 화면에 보이는 하단 Google 검색창 위젯 뷰 */
    private static View barView() {
        View c = sContainer.get();
        if (c == null || !c.isAttachedToWindow() || !c.isShown()) return null;
        try {
            Object v = XposedHelpers.callMethod(c, "getSearchBoxWidgetView");
            if (v instanceof android.appwidget.AppWidgetHostView) {
                AppWidgetProviderInfo pi = ((android.appwidget.AppWidgetHostView) v).getAppWidgetInfo();
                if (pi != null && pi.provider != null && !GOOGLE_PKG.equals(pi.provider.getPackageName())) return null;
                View view = (View) v;
                return view.getWidth() > 0 && view.getHeight() > 0 ? view : null;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** 닫히는 창(하나 또는 배열)이 Google 앱인지 — 작업 정보(RunningTaskInfo) 필드를 찾아 확인 */
    private static boolean isGoogleTarget(Object t) {
        if (t == null) return false;
        if (t.getClass().isArray()) {
            for (int i = 0; i < Array.getLength(t); i++) if (isGoogleTarget(Array.get(t, i))) return true;
            return false;
        }
        if (t instanceof Collection) {
            for (Object o : (Collection<?>) t) if (isGoogleTarget(o)) return true;
            return false;
        }
        for (Class<?> c = t.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (f.getType() != ActivityManager.RunningTaskInfo.class) continue;
                try {
                    f.setAccessible(true);
                    ActivityManager.RunningTaskInfo ti = (ActivityManager.RunningTaskInfo) f.get(t);
                    if (ti == null) continue;
                    for (ComponentName cn : new ComponentName[]{ti.baseActivity, ti.topActivity, ti.realActivity, ti.origActivity}) {
                        if (cn != null && GOOGLE_PKG.equals(cn.getPackageName())) return true;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return false;
    }

    private static final java.util.Map<String, Integer> sLogCount = new java.util.HashMap<>();

    private static void logLimited(String key, String s) {
        synchronized (sLogCount) {
            int n = sLogCount.getOrDefault(key, 0);
            if (n >= 3) return;
            sLogCount.put(key, n + 1);
        }
        log(s);
    }

    private static void log(String s) {
        XposedBridge.log(TAG + s);
    }
}
