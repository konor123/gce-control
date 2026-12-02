# GCE 컨트롤러 (gce-control)

Google Cloud Compute Engine 인스턴스를 폰에서 간편하게 켜고 끄는 안드로이드 앱.

- **RUNNING → 일시정지(Suspend)**: RAM 상태가 저장돼 재개 시 그대로 복원, 컴퓨팅 요금 중단 (최대 60일 유지)
- **SUSPENDED → 재개(Resume)**
- **TERMINATED → 시작(Start)**
- **RUNNING → 정지(Stop)** 도 지원

## 홈 화면 위젯

- **1x4 위젯**: 인스턴스 이름·영역·상태 + 재개/일시정지 버튼 + 새로고침 (한 줄 타일 높이를 꽉 채움)
- **1x1 위젯**: 상태 + 스마트 액션 버튼 1개 (실행 중→일시정지, 일시정지됨→재개, 종료됨→시작)
- 위젯을 배치하면 설정 화면에서 이 위젯이 조작할 인스턴스를 하나 고른다 (위젯마다 다른 인스턴스 가능)
- 위젯에서 재개/일시정지/시작을 누르면 바로 지문 창이 뜬다 — 지문 확인에 성공해야 실행된다 (지문 확인이 꺼져 있거나 사용할 수 없으면 확인 팝업이 대신 뜬다)
- 앱에서도 시작/재개/일시정지/정지 버튼을 누르면 바로 지문 창이 뜬다 (지문 확인이 꺼져 있거나 사용할 수 없으면 확인 팝업이 대신 뜬다)
- 위젯 상태는 앱 새로고침/동작 완료 시와 30분마다 자동 갱신되며, 위젯 본문을 탭해도 새로고침된다

## 사용법

1. APK 설치
2. Google Cloud 콘솔에서 대상 프로젝트의 서비스 계정을 만든다
   - 역할: **Compute 인스턴스 관리자(v1)** (`compute.instanceAdmin.v1`)
   - Compute Engine API 사용 설정 필요
   - 키(JSON)를 내려받는다
3. 앱 설정 화면에서 그 JSON 파일을 가져오면 인스턴스 목록이 뜬다

자격증명(JSON 키)은 앱 전용 내부 저장소에만 보관되며 기기 백업에서 제외된다
(`allowBackup=false`). 프로젝트를 직접 지정하지 않으면 JSON의 `project_id`를 사용한다.

전원 동작(시작/재개/일시정지/정지)은 실행 전에 지문 또는 기기 PIN으로 확인한다
(앱과 위젯 모두, 설정에서 끌 수 있음). 지문 정보는 앱으로 넘어오지 않는다.

## 개발

- 패키지: `com.ju.gcecontrol`, Kotlin, minSdk 26 / targetSdk 34
- 인증은 서비스 계정 JWT bearer 교환 방식을 JDK 표준 API만으로 구현 (외부 인증 라이브러리 없음)
- API: Compute Engine REST v1 — aggregated list, `start`/`resume`/`suspend`/`stop`, zone operation 폴링
- 릴리스: 태그 `v*.*.*`를 푸시하면 GitHub Actions가 고정 서명 키로 빌드해 Release에 APK를 올린다
  (릴리스 설명은 CHANGELOG.md에서 추출)
