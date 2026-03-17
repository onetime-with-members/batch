# 아키텍처 & 기술 선정 이유

> 마지막 업데이트: 2026-03-17

---

## 시스템 아키텍처

```mermaid
flowchart TB
    subgraph Backend["onetime-backend"]
        API[REST API]
        SQS_PUB[SQS Publisher]
    end

    subgraph Batch["onetime-batch"]
        SCHED[BatchSchedulerConfig<br/>매일 09:00 KST]
        JOBS[Spring Batch Jobs x6]
        SQS_LISTENER[SQS Listener<br/>EmailEventListener]
        SES_SENDER[SesEmailSender]
        LOG_SVC[EmailLogService]
    end

    subgraph AWS["AWS 인프라"]
        SQS[(SQS Queue)]
        SES[SES 이메일 발송]
        RDS[(MySQL RDS<br/>공유 DB)]
    end

    USER([사용자]) --> API
    API --> SQS_PUB
    SQS_PUB --> SQS

    SCHED --> JOBS
    JOBS -->|JdbcPagingItemReader| RDS
    JOBS --> SES_SENDER
    JOBS -->|EmailLogWriter| LOG_SVC

    SQS --> SQS_LISTENER
    SQS_LISTENER --> SES_SENDER
    SQS_LISTENER --> LOG_SVC

    SES_SENDER --> SES
    LOG_SVC -->|email_logs INSERT/UPDATE| RDS
```

---

## 기술 스택 선정 이유

### Spring Batch vs 단순 @Scheduled

| 기준 | Spring Batch | @Scheduled |
|------|-------------|------------|
| 재시작/재시도 | Job 메타데이터 기반 자동 관리 | 직접 구현 필요 |
| 청크 처리 | Reader-Processor-Writer 패턴 | 직접 구현 |
| 실행 이력 | BATCH_JOB_EXECUTION 테이블 | 없음 |
| 모니터링 | Spring Batch Admin 연동 가능 | 없음 |

> **결정**: 6개 이메일 시나리오를 안정적으로 관리하기 위해 Spring Batch 채택

### AWS SES vs Spring Mail (SMTP)

| 기준 | AWS SES | Spring Mail |
|------|---------|-------------|
| 처리량 | 최대 14,000건/초 (프로덕션) | SMTP 서버 의존 |
| 바운스/컴플레인 | SNS 알림 자동 연동 | 직접 구현 |
| 비용 | $0.10/1,000건 | 메일 서버 운영비 |
| 인프라 | AWS SDK 통합 | 별도 SMTP 서버 필요 |

> **결정**: 백엔드와 동일한 AWS 인프라에서 SES 직접 발송

### SQS 이벤트 기반 vs 배치 전용

| 기준 | SQS + Batch 혼합 | Batch 전용 |
|------|-----------------|-----------|
| 실시간성 | SQS: 즉시 발송 가능 | 스케줄 시점까지 대기 |
| 확장성 | 독립 스케일링 | 배치 처리량에 제한 |
| 중복 방지 | 비관적 락 (SELECT FOR UPDATE) | Reader 쿼리 NOT EXISTS |

> **결정**: 스케줄 배치(6개 시나리오) + SQS 이벤트(백엔드 실시간 발송) 혼합 아키텍처

---

## 이메일 발송 파이프라인

### 스케줄 배치 흐름

```mermaid
sequenceDiagram
    participant S as Scheduler
    participant R as JdbcPagingItemReader
    participant DB as MySQL
    participant W as EmailLogWriter
    participant SES as AWS SES

    S->>R: 매일 09:00 Job 실행
    R->>DB: SELECT 대상 유저 (조건 + NOT EXISTS 중복체크)
    DB-->>R: EmailTargetDto 목록
    R->>W: chunk(100) 전달
    loop 각 대상자
        W->>SES: send(to, subject, content)
        SES-->>W: 성공/실패
        W->>DB: INSERT email_logs (SENT/FAILED)
    end
```

### SQS 이벤트 흐름

```mermaid
sequenceDiagram
    participant BE as Backend
    participant SQS as SQS Queue
    participant L as EmailEventListener
    participant SVC as EmailLogService
    participant SES as AWS SES

    BE->>SQS: 이메일 이벤트 발행 (email_logs QUEUED로 INSERT)
    SQS->>L: 메시지 수신
    L->>SVC: tryClaimForSending (QUEUED → PROCESSING, FOR UPDATE)
    SVC-->>L: true/false
    L->>SES: send(to, subject, content)
    SES-->>L: 성공/실패
    L->>SVC: updateStatus (PROCESSING → SENT/FAILED)
```

---

## 중복 발송 방지 전략

### 스케줄 배치

- **Reader 쿼리 레벨**: `NOT EXISTS (SELECT 1 FROM email_logs WHERE user_id = ? AND target_group = ?)`
- 인덱스: `idx_email_logs_user_target (user_id, target_group)`

### SQS 이벤트

- **비관적 락**: `SELECT ... FOR UPDATE` + 상태 전이 (QUEUED → PROCESSING → SENT)
- SQS 재시도 시 PROCESSING/SENT 상태면 스킵

---

## DB 스키마

```mermaid
erDiagram
    email_logs {
        BIGINT id PK
        BIGINT user_id FK
        VARCHAR recipient
        VARCHAR subject
        TEXT content
        VARCHAR content_type
        VARCHAR status
        TEXT error_message
        VARCHAR target_group
        DATETIME sent_at
    }

    users ||--o{ email_logs : "user_id"
```

### 인덱스

| 인덱스 | 컬럼 | 용도 |
|--------|------|------|
| `idx_email_logs_user_target` | `(user_id, target_group)` | 중복 발송 체크 |
| `idx_events_confirmed_at` | `(confirmed_at)` | 이벤트 확정 시각 조회 |

---

## 배치 시나리오 6종

| # | Job | target_group | 조건 | 목적 |
|---|-----|-------------|------|------|
| 1 | firstEventReminderJob | first_event_reminder | 가입 2일 후 이벤트 0개 | 첫 이벤트 유도 |
| 2 | dormantReturnJob | dormant_return | 30일 이상 미접속 | 휴면 복귀 |
| 3 | vipThanksJob | vip_thanks | 이벤트 5개+ 생성 | VIP 감사 |
| 4 | eventCompletionJob | event_completion | 이벤트 생성 7일 후 미확정 | 확정 유도 |
| 5 | participantToHostJob | participant_to_host | 참여만, 생성 0개 (7일 경과) | 호스트 전환 유도 |
| 6 | firstConfirmCongratsJob | first_confirm_congrats | 첫 이벤트 확정 1일 후 | 첫 성공 축하 |

---

## 핵심 의존성 버전

| 의존성 | 버전 | 용도 |
|--------|------|------|
| Spring Boot | 3.5.10 | 프레임워크 |
| Spring Batch | 5.2.x | 배치 처리 |
| AWS SDK (BOM) | 2.25.30 | SES 이메일 발송 |
| Spring Cloud AWS SQS | 3.2.0 | SQS 메시지 소비 |
| MySQL Connector | 런타임 | DB 드라이버 |
| Testcontainers | 테스트 | 통합 테스트 |
