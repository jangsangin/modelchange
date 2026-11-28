package com.leseraphim.launcher;

/** 설정 키 모음 (모듈 설정 화면과 후킹 코드가 함께 사용) */
public final class Prefs {
    private Prefs() {}

    public static final String MODULE_PKG = "com.leseraphim.launcher";
    public static final String LAUNCHER_PKG = "com.android.launcher";
    public static final String FILE = "settings";

    /** 레이어 애니메이션 수정 — 모든 앱에 아이콘 가장자리 확장 적용 */
    public static final String LAYER_ANIM_FIX = "layer_anim_fix";
    /** 아이콘 등장(잠금 해제) 애니메이션 끄기 */
    public static final String DISABLE_UNLOCK_ANIM = "disable_unlock_anim";
}
