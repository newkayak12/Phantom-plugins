# Support for Terraform 변경 이력

## 미배포

- 한국어 IDE에서 플러그인 설명이 한국어로 나온다. (#225)
## 0.2.0 (2026-11-29)

- 블록 종류, `resource`·`data`의 타입 라벨, 그리고 AWS·Google Cloud·Azure·Kubernetes·Helm 등 자주 쓰는 리소스의 인자 이름을 자동 완성한다. 이름 목록은 플러그인에 들어 있어 네트워크를 쓰지 않는다. (#208)

## 0.1.1 (2026-11-28)

- 표시 이름을 바꿨다: Phantom for Terraform → Support for Terraform. 플러그인 id와 기능은 그대로다. (#202)

## 0.1.0 (2026-11-27)

- 첫 배포: `.tf`·`.tfvars` 강조, 문법 오류, 서식 정리, 구조 보기, `var.`·`local.`·`module.`·`data.`·리소스 주소의 선언 이동·사용처 찾기·이름 바꾸기, 선언 없는 주소 경고. (#198)
