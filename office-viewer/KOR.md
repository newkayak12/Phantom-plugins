# Phantom Office Viewer
`dev.phantom.office-viewer` · [English](./README.md)

Word, Excel, PowerPoint 파일을 "바이너리 파일" 안내 대신 에디터 탭에서 읽기 전용으로 엽니다.

- **스프레드시트** (`xlsx`, `xls`): 시트마다 탭 하나, 열 문자가 붙은 표로 보여 줍니다. 셀 값은 Excel에 보이는 그대로
  나옵니다(숫자·날짜 형식 적용, 수식 계산).
- **문서** (`docx`, `doc`): 문단과 표를 순서대로 보여 주고, `docx`에 들어 있는 이미지는 그 자리에 보여 줍니다. 오래된
  `doc` 파일은 문단 텍스트를 보여 줍니다.
- **프레젠테이션** (`pptx`, `ppt`): 슬라이드마다 그림으로 그리고 그 아래 텍스트를 보여 줍니다.

파일은 탭을 열 때 백그라운드 스레드에서 [Apache POI](https://poi.apache.org/)(Apache 2.0)로 읽습니다. 파일을 저장하지 않고,
시작할 때 하는 일이 없으며 네트워크 요청도 하지 않습니다. 암호화된 파일은 오류를 보여 줍니다.
