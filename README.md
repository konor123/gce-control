# GCE 컨트롤러 (gce-control)

Google Cloud Compute Engine 인스턴스를 폰에서 간편하게 켜고 끄는 안드로이드 앱.

- **RUNNING → 일시정지(Suspend)**: RAM 상태가 저장돼 재개 시 그대로 복원, 컴퓨팅 요금 중단 (최대 60일 유지)
- **SUSPENDED → 재개(Resume)**
- **TERMINATED → 시작(Start)**
- **RUNNING → 정지(Stop)** 도 지원

## 사용법

1. APK 설치
2. Google Cloud 콘솔에서 대상 프로젝트의 서비스 계정을 만든다
   - 역할: **Compute 인스턴스 관리자(v1)** (`compute.instanceAdmin.v1`)
   - Compute Engine API 사용 설정 필요
   - 키(JSON)를 내려받는다
3. 앱 설정 화면에서 그 JSON 파일을 가져오면 인스턴스 목록이 뜬다

자격증명(JSON 키)은 앱 전용 내부 저장소에만 보관되며 기기 백업에서 제외된다
(`allowBackup=false`). 프로젝트를 직접 지정하지 않으면 JSON의 `project_id`를 사용한다.

## 개발

- 패키지: `com.ju.gcecontrol`, Kotlin, minSdk 26 / targetSdk 34
- 인증은 서비스 계정 JWT bearer 교환 방식을 JDK 표준 API만으로 구현 (외부 인증 라이브러리 없음)
- API: Compute Engine REST v1 — aggregated list, `start`/`resume`/`suspend`/`stop`, zone operation 폴링
- 릴리스: 태그 `v*.*.*`를 푸시하면 GitHub Actions가 고정 서명 키로 빌드해 Release에 APK를 올린다
  (릴리스 설명은 CHANGELOG.md에서 추출)
