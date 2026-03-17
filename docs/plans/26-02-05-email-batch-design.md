# 이메일 배치 시스템 설계

## 개요
OneTime 서비스 리텐션 향상을 위한 조건 기반 이메일 자동 발송 배치 시스템

## 기술 스택
- Java 21, Spring Boot 3.5.10, Spring Batch 5.2.x
- Spring Data JPA, MySQL (백엔드와 동일 DB)
- Spring Mail (SMTP)

## 배치 시나리오 (6개)

| # | Job | target_group | 조건 | 목적 |
|---|-----|--------------|------|------|
| 1 | firstEventReminderJob | first_event_reminder | 가입 후 2일간 이벤트 0개 | 서비스 활성화 |
| 2 | dormantReturnJob | dormant_return | 30일 이상 미접속 | 리텐션 |
| 3 | vipThanksJob | vip_thanks | 이벤트 5개 이상 생성 | 로열티 |
| 4 | eventCompletionJob | event_completion | 이벤트 생성 후 7일간 미확정 | 전환율 |
| 5 | participantToHostJob | participant_to_host | 참여만, 이벤트 생성 0개 (7일 경과) | 호스트 전환 |
| 6 | firstConfirmCongratsJob | first_confirm_congrats | 첫 이벤트 확정 후 1일 | 성공 경험 강화 |

## 실행 주기
- 매일 오전 9시 (cron: `0 0 9 * * *`)
- 6개 Job 순차 실행

## 중복 발송 방지
- `email_logs` 테이블의 `user_id` + `target_group` 조합으로 체크
- Reader 쿼리에 `NOT EXISTS (SELECT 1 FROM email_logs ...)` 포함

## Job 구조
```
Reader (JDBC Paging) → Processor (이메일 발송) → Writer (email_logs 저장)
```
- Reader: Job별 다른 SQL 쿼리
- Processor: Job별 개별 (EmailContentProvider로 내용 생성 → EmailSendService로 발송)
- Writer: 공통 EmailLogWriter (email_logs 테이블에 결과 저장)

## 선행 작업 (백엔드)
- events 테이블에 `confirmed_at`, `confirmed_schedule_id` 컬럼 추가
- Status enum에 CONFIRMED 추가
- `@SQLRestriction` 수정 (CONFIRMED도 조회되도록)

## 제외 사항
- 신규 가입 환영 이메일: 백엔드 실시간 발송 (하루 10명, 즉시성 필요)
- 투표 독려 이메일: 트랜잭션 알림 성격 → 배치 부적합
- 마케팅/정보성 구분: 추후 결정
