package com.leseraphim.launcher;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.WindowInsetsController;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toast;

import com.leseraphim.launcher.ui.CouiSwitch;
import com.leseraphim.launcher.ui.Theme;
import com.leseraphim.launcher.ui.Ui;

import java.util.ArrayDeque;

/** 모듈 설정 화면 */
public class MainActivity extends Activity {
    private FrameLayout root;
    private Theme theme;
    private Ui ui;
    private SharedPreferences prefs;
    private boolean moduleActive;
    private final ArrayDeque<Runnable> stack = new ArrayDeque<>();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        theme = new Theme(this);
        ui = new Ui(this, theme);
        prefs = openPrefs();

        root = new FrameLayout(this);
        root.setBackgroundColor(theme.bg);
        root.setFitsSystemWindows(true);
        setContentView(root);
        getWindow().setStatusBarColor(theme.bg);
        getWindow().setNavigationBarColor(theme.bg);
        WindowInsetsController ic = getWindow().getInsetsController();
        if (ic != null) {
            int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            ic.setSystemBarsAppearance(theme.dark ? 0 : light, light);
        }
        open(this::showMain);
    }

    /** LSPosed가 모듈을 켜 둔 경우에만 MODE_WORLD_READABLE 이 허용됨 → 활성 여부 판단에도 사용 */
    @SuppressWarnings("deprecation")
    private SharedPreferences openPrefs() {
        try {
            SharedPreferences p = getSharedPreferences(Prefs.FILE, Context.MODE_WORLD_READABLE);
            moduleActive = true;
            return p;
        } catch (SecurityException e) {
            moduleActive = false;
            return getSharedPreferences(Prefs.FILE, Context.MODE_PRIVATE);
        }
    }

    private void open(Runnable page) {
        stack.push(page);
        page.run();
    }

    @Override
    public void onBackPressed() {
        if (stack.size() > 1) {
            stack.pop();
            stack.peek().run();
        } else {
            super.onBackPressed();
        }
    }

    // ───────────── 메인 화면 ─────────────
    private void showMain() {
        LinearLayout col = ui.page(root, "LeSeraphim 런처", null);

        if (!moduleActive) {
            ui.section(col, "모듈 상태");
            LinearLayout warn = ui.card(col);
            ui.row(warn, "모듈이 활성화되지 않았습니다",
                    "LSPosed에서 이 모듈을 켜고 범위에 \"시스템 홈 앱\"(com.android.launcher)을 선택한 뒤 이 앱을 다시 여세요.",
                    null, null);
        }

        ui.section(col, "Powered By LeSeraphim");
        LinearLayout top = ui.card(col);
        ui.row(top, "런처 재시작", "방금 바꾼 설정을 적용합니다. 홈 화면이 잠시 다시 열립니다.",
                null, v -> restartLauncher());

        ui.section(col, "기능");
        LinearLayout f = ui.card(col);
        ui.row(f, "애니메이션", "레이어 애니메이션 · 아이콘 등장 애니메이션", ui.arrow(),
                v -> open(this::showAnimation));
    }

    // ───────────── 애니메이션 화면 ─────────────
    private void showAnimation() {
        LinearLayout col = ui.page(root, "애니메이션", v -> onBackPressed());

        ui.section(col, "애니메이션 스타일");
        LinearLayout style = ui.card(col);
        switchRow(style, "레이어 애니메이션 수정",
                "앱 열기/닫기 애니메이션에서 아이콘 가장자리 픽셀을 자연스럽게 확장합니다. 순정에서 제외된 앱에도 적용합니다",
                Prefs.LAYER_ANIM_FIX);

        ui.section(col, "아이콘 등장 애니메이션");
        LinearLayout unlock = ui.card(col);
        switchRow(unlock, "등장 애니메이션 끄기",
                "잠금 해제 시 아이콘이 날아오는 애니메이션을 끕니다.",
                Prefs.DISABLE_UNLOCK_ANIM);

        ui.footnote(col, "설정을 바꾼 뒤 처음 화면의 \"런처 재시작\"을 눌러야 적용됩니다.");
    }

    private void switchRow(LinearLayout card, String title, String summary, String key) {
        CouiSwitch sw = new CouiSwitch(this, theme);
        sw.setChecked(prefs.getBoolean(key, false), false);
        sw.setOnChange(on -> {
            prefs.edit().putBoolean(key, on).apply();
            toast("런처를 재시작하면 적용됩니다");
        });
        ui.row(card, title, summary, sw, v -> sw.performClick());
    }

    // ───────────── 런처 재시작 (루트 필요) ─────────────
    private void restartLauncher() {
        new Thread(() -> {
            boolean ok;
            try {
                Process p = Runtime.getRuntime().exec(new String[]{
                        "su", "-c", "am force-stop " + Prefs.LAUNCHER_PKG});
                ok = p.waitFor() == 0;
            } catch (Exception e) {
                ok = false;
            }
            final boolean result = ok;
            new Handler(Looper.getMainLooper()).post(() ->
                    toast(result ? "런처를 재시작했습니다" : "루트 권한이 필요합니다. KernelSU에서 이 앱에 루트를 허용하세요"));
        }).start();
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        recreate();
    }
}
