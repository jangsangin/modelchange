package com.leseraphim.launcher;

import android.app.Activity;
import android.content.ComponentName;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.OvershootInterpolator;

import java.lang.reflect.Method;
import java.util.WeakHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * 하단 검색창(Google 검색 위젯) 관련 기능.
 * 1) 길게 눌러 나오는 "모양 사용자 지정"이 Breeno 화면 대신 Google 검색 위젯 꾸미기 화면을 열게 함.
 *    순정 해외판 설정 화면이 쓰는 방식 그대로: 런처 위젯 호스트로 위젯 설정(Configure) 화면을 염.
 * 2) 검색창을 누른 채로 움직이면 손가락을 따라 살짝 움직이고, 손을 떼면 제자리로 튕겨 돌아옴.
 *    터치 이벤트는 건드리지 않고 화면 표시만 바꿈 → 탭·길게 누르기·제스처는 순정 그대로.
 */
final class SearchBarHook {
    private SearchBarHook() {}

    private static final String TAG = "LeSeraphimLauncher: ";
    private static final String GOOGLE_PKG = "com.google.android.googlequicksearchbox";
    private static final String CLS_CONTAINER = "com.android.launcher.bottomsearch.BottomSearchBoxContainerView";
    private static final String CLS_SHORTCUT_APPEARANCE =
            "com.android.launcher3.popup.OplusBaseSystemShortcut$CustomizeSearchBoxAppearance";
    private static final String CLS_POPUP_MANAGER = "com.android.launcher3.popup.PopupMenuManager";
    /** 순정 해외판 설정 화면과 같은 요청 코드 */
    private static final int REQUEST_CUSTOMIZE = 13;

    // ───────────── 1. Google 검색창 꾸미기 ─────────────
    static void hookGoogleCustomize(ClassLoader cl) {
        try {
            Class<?> shortcut = XposedHelpers.findClass(CLS_SHORTCUT_APPEARANCE, cl);
            Method start = android.appwidget.AppWidgetHost.class.getMethod("startAppWidgetConfigureActivityForResult",
                    Activity.class, int.class, int.class, int.class, Bundle.class);
            XposedHelpers.findAndHookMethod(shortcut, "onClick", View.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        Object target = XposedHelpers.getObjectField(param.thisObject, "mTarget");
                        Object info = XposedHelpers.getObjectField(param.thisObject, "mItemInfo");
                        if (!(target instanceof Activity) || info == null) return;
                        ComponentName cn = (ComponentName) XposedHelpers.callMethod(info, "getTargetComponent");
                        if (cn == null || !GOOGLE_PKG.equals(cn.getPackageName())) return; // Google 위젯이 아니면 순정
                        int id = XposedHelpers.getIntField(info, "appWidgetId");
                        if (id == -1) return;
                        Object host = XposedHelpers.callMethod(target, "getAppWidgetHost");
                        start.invoke(host, target, id, 0x10000000, REQUEST_CUSTOMIZE, null);
                        closePopup(cl);
                        param.setResult(null);
                        log("search bar: opened Google customize for widget " + id);
                    } catch (Throwable t) {
                        log("search bar: Google customize failed, falling back to stock " + t);
                    }
                }
            });
            log("search bar customize hook ok");
        } catch (Throwable t) {
            log("search bar customize hook failed: " + t);
        }
    }

    private static void closePopup(ClassLoader cl) {
        try {
            XposedHelpers.callStaticMethod(XposedHelpers.findClass(CLS_POPUP_MANAGER, cl), "closeOpenContainerCompat");
        } catch (Throwable ignored) {
        }
    }

    // ───────────── 2. 누른 채로 움직이기 ─────────────
    private static final class Touch {
        float downX, downY;
        View target;
    }

    private static final WeakHashMap<View, Touch> touches = new WeakHashMap<>();

    static void hookPressMove(ClassLoader cl) {
        try {
            Class<?> container = XposedHelpers.findClass(CLS_CONTAINER, cl);
            XposedHelpers.findAndHookMethod(container, "dispatchTouchEvent", MotionEvent.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        onTouch((View) param.thisObject, (MotionEvent) param.args[0]);
                    } catch (Throwable t) {
                        log("search bar: press move failed " + t);
                    }
                }
            });
            log("search bar press move hook ok");
        } catch (Throwable t) {
            log("search bar press move hook failed: " + t);
        }
    }

    private static void onTouch(View container, MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                View target = searchView(container);
                if (target == null) return;
                Touch t = new Touch();
                t.downX = ev.getRawX();
                t.downY = ev.getRawY();
                t.target = target;
                touches.put(container, t);
                target.animate().cancel();
                target.animate().scaleX(0.96f).scaleY(0.96f).setDuration(120)
                        .setInterpolator(null).start();
                break;
            }
            case MotionEvent.ACTION_MOVE: {
                Touch t = touches.get(container);
                if (t == null) return;
                float density = container.getResources().getDisplayMetrics().density;
                t.target.setTranslationX(rubber(ev.getRawX() - t.downX, density));
                t.target.setTranslationY(rubber(ev.getRawY() - t.downY, density));
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                Touch t = touches.remove(container);
                if (t == null) return;
                release(t.target);
                break;
            }
            default:
                break;
        }
    }

    /** 끌수록 덜 따라오는 고무줄 느낌 (최대 약 36dp) */
    private static float rubber(float d, float density) {
        float max = 36f * density;
        return (float) (max * Math.tanh(d / (max * 2.5f)));
    }

    private static void release(View v) {
        v.animate().cancel();
        v.animate().scaleX(1f).scaleY(1f).translationX(0f).translationY(0f)
                .setDuration(380).setInterpolator(new OvershootInterpolator(1.6f)).start();
    }

    private static View searchView(View container) {
        try {
            Object v = XposedHelpers.callMethod(container, "getSearchBoxWidgetView");
            if (v instanceof View) return (View) v;
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static void log(String s) {
        XposedBridge.log(TAG + s);
    }
}
