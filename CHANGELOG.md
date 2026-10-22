# Changelog

## v1.0.1
- 동작 API 호출 시 요청 본문을 보내지 않도록 수정 (공식 스펙: start/stop/suspend/resume은 본문이 비어 있어야 함 — 서버가 엄격히 검사하면 v1.0.0의 "{}" 본문이 400을 받을 수 있던 문제)
- 로컬 SSD 인스턴스의 정지/일시정지 지원: 디스크를 감지해 discardLocalSsd=true로 실행하고, 확인 창에 데이터 삭제 경고를 표시
- 인스턴스 목록 페이지네이션 처리 (기본 500개 상한에서 무음으로 잘리던 문제)
- 작업 중 화면이 종료/회전된 경우 콜백이 죽은 화면에 닿아 크래시할 수 있던 문제 가드
- 상단 액션바 제거 (화면 내 제목과 이중 표시되던 것 정리)

## v1.0.0
- 첫 릴리스: Google Compute Engine 인스턴스 목록 조회 + 상태별 조작
  - RUNNING: 일시정지(Suspend) / 정지(Stop)
  - SUSPENDED: 재개(Resume)
  - TERMINATED: 시작(Start)
- 인증: 서비스 계정 JSON 키 가져오기 (JWT bearer 방식, 외부 라이브러리 없음)
  - 프로젝트는 JSON의 project_id 자동 사용, 설정에서 직접 지정도 가능
- 동작 실행 후 zone operation 완료까지 폴링, 상태는 30초 자동 새로고침
- 화면 하단 로그 뷰 (최근 200줄)
