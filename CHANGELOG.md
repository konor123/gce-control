# Changelog

## v1.0.0
- 첫 릴리스: Google Compute Engine 인스턴스 목록 조회 + 상태별 조작
  - RUNNING: 일시정지(Suspend) / 정지(Stop)
  - SUSPENDED: 재개(Resume)
  - TERMINATED: 시작(Start)
- 인증: 서비스 계정 JSON 키 가져오기 (JWT bearer 방식, 외부 라이브러리 없음)
  - 프로젝트는 JSON의 project_id 자동 사용, 설정에서 직접 지정도 가능
- 동작 실행 후 zone operation 완료까지 폴링, 상태는 30초 자동 새로고침
- 화면 하단 로그 뷰 (최근 200줄)
