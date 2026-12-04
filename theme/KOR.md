# Phantom Theme

`dev.phantom.theme` · [English](./README.md)

Phantom의 기본 모양인 Phantom Dark와 Phantom Light입니다. 거의 검은 프레임 위에 숯색 패널을 두고, 선택·탭·캐럿·포커스에 앱 아이콘의 호박색을 쓰며, 에디터 색은 조금 더 따뜻합니다. 둘 다 플랫폼의 Islands 테마를 바탕으로 합니다. 색만 바꾸고 실행되는 코드는 없습니다.

추가 테마(각각 전용 에디터 색 구성 포함):

- Phantom Midnight: 깊은 청흑색에 차가운 청록 강조색(다크).
- Phantom Dusk: 따뜻한 어두운 배경에 보라색 키워드와 주황 강조색(다크).
- Phantom Paper: 따뜻한 미색 배경에 눈부심을 줄인 색(라이트).
- Phantom High Contrast Dark: 검은 배경에 밝은 색, 코드 글자 대비 7:1 이상(WCAG AAA)(다크).

이 네 테마는 `tools/generate-themes.py`가 만들지 않으니 파일을 직접 고칩니다.

Phantom에 번들됩니다. 0.1.0 전에는 Phantom 저장소(`plugins/phantom-theme`)에서 빌드했습니다.

테마 파일은 Phantom 체크아웃의 Islands 테마에서 `python3 -I theme/tools/generate-themes.py [<Phantom 체크아웃>]`(기본 `../Phantom-IDEA`)로 다시 만듭니다. 바꾸는 값은 `tools/generate-themes.py`와 `tools/PhantomDarkScheme.overrides.xml`에 있습니다.
