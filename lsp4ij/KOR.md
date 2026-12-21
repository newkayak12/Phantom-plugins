# Phantom Language Server Client
`dev.phantom.lsp4ij` · [English](./README.md)

언어 서버(LSP)와 디버그 어댑터(DAP) 클라이언트입니다. 언어 서버가 주는 코드 완성, 이동, 진단, 포맷, 호버 등을 쓰고, 디버그 어댑터로
디버깅합니다. 언어별 플러그인(예: Swift)이 이 위에서 동작하며, Settings | Languages & Frameworks | Language Servers에서 서버를 직접
추가할 수도 있습니다.

Red Hat, Inc.의 [LSP4IJ](https://github.com/redhat-developer/lsp4ij) 0.31.0을 Eclipse Public License 2.0([LICENSE](./LICENSE))으로
가져와 Phantom의 id로 만들었습니다. `com.redhat.devtools.lsp4ij`는 별칭으로 남아 LSP4IJ용 플러그인이 그대로 동작합니다. 원본과 달라진
부분은 이 저장소의 Git 기록에 있고 `phantom-idea:`로 표시합니다.

이 빌드에 없는 것: 노트북 셀(Phantom에는 Notebook Files 플러그인이 없음).

네트워크: 스스로는 연결하지 않습니다. 열린 파일에 맞는 언어 서버나 디버그 어댑터가 설정돼 있을 때만 실행하고, 서버 템플릿의 설치기는
사용자가 설치할 때만 서버를 내려받습니다.
