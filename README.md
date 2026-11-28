# LeSeraphim 런처

ColorOS 17 시스템 홈 앱(`com.android.launcher`, 17.5.x)에 기능을 더하는 LSPosed 모듈입니다.

## 기능
**애니메이션**
- 레이어 애니메이션 수정: 앱 열기/닫기 때 아이콘 가장자리 확장을 순정에서 제외된 앱에도 적용
- 등장 애니메이션 끄기: 잠금 해제 시 아이콘이 날아오는 애니메이션 끄기

## 설치
1. [Releases → 최신 빌드](../../releases/tag/latest)에서 `LeSeraphimLauncher.apk` 받아 설치
2. LSPosed에서 모듈 켜기 → 범위에 **시스템 홈 앱**(com.android.launcher) 선택
3. 앱에서 기능을 켜고 **런처 재시작** (KernelSU 루트 허용 필요)

설정은 런처가 시작될 때 읽으므로, 바꾼 뒤에는 꼭 런처를 재시작하세요.

Powered By LeSeraphim
