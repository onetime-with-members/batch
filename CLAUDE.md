# CLAUDE.md

이 파일은 Claude Code가 이 프로젝트에서 작업할 때 참조하는 가이드입니다.

---

## 프로젝트 개요

**onetime-batch** - Spring Boot 3.5.10 기반 이메일 배치 발송 시스템

OneTime 일정 조율 서비스의 리텐션 향상을 위한 조건 기반 이메일 자동 발송 배치 애플리케이션입니다.

### 기술 스택
| 구분 | 기술 |
|------|------|
| Language | Java 21 |
| Framework | Spring Boot 3.5.10 |
| Batch | Spring Batch 5.2.x |
| ORM | Spring Data JPA |
| Database | MySQL (백엔드와 동일 DB) |
| Email | AWS SES (직접 발송) |
| Message Queue | AWS SQS (백엔드 이벤트 소비) |
| Connection Pool | HikariCP |

### 주요 기능
- **6개 이메일 배치 Job**: 조건별 자동 이메일 발송 (매일 오전 9시)
- **SQS 이벤트 소비**: 백엔드 실시간 이메일 이벤트 처리
- 중복 발송 방지 (email_logs 테이블 기반 + 비관적 락)
- 이메일 상태 관리 (QUEUED → PROCESSING → SENT/FAILED)

---

## 빌드 및 실행

```bash
# 빌드
./gradlew build

# 로컬 실행
./gradlew bootRun -Dspring.profiles.active=local

# 컴파일 체크
./gradlew compileJava

# 테스트
./gradlew test
```

### 프로필
| 프로필 | DB | SQS | 스케줄러 | 설명 |
|--------|-----|-----|----------|------|
| `local` | localhost MySQL | 비활성화 | 비활성화 | 수동 실행 |
| `dev` | 개발 MySQL (환경변수) | 활성화 | 활성화 | 개발 환경 |

### 환경변수 (dev 프로필)
| 변수명 | 설명 |
|--------|------|
| `DB_URL` | MySQL JDBC URL |
| `DB_USERNAME` | DB 사용자명 |
| `DB_PASSWORD` | DB 비밀번호 |
| `AWS_ACCESS_KEY_ID` | AWS 액세스 키 |
| `AWS_SECRET_ACCESS_KEY` | AWS 시크릿 키 |
| `AWS_SES_FROM_EMAIL` | 발신 이메일 주소 |
| `AWS_SQS_EMAIL_QUEUE_NAME` | SQS 큐 이름 |

---

## 프로젝트 구조

```
src/main/java/server/onetime/batch/
├── OnetimeBatchApplication.java
├── config/
│   ├── DataSourceConfig.java           # HikariCP DataSource
│   ├── JpaConfig.java                  # JPA + 트랜잭션
│   ├── BatchSchedulerConfig.java       # 배치 스케줄러 (매일 9시)
│   └── SesConfig.java                  # AWS SES 클라이언트
├── listener/
│   └── EmailEventListener.java         # SQS 메시지 리스너
├── jobs/
│   ├── common/
│   │   └── EmailLogWriter.java         # 공통 Writer (SES 발송 + email_logs 저장)
│   ├── firstEventReminder/             # 시나리오 1: 첫 이벤트 유도
│   ├── dormantReturn/                  # 시나리오 2: 휴면 복귀
│   ├── vipThanks/                      # 시나리오 3: VIP 감사
│   ├── eventCompletion/                # 시나리오 4: 이벤트 완료 유도
│   ├── participantToHost/              # 시나리오 5: 재참여 유도
│   └── firstConfirmCongrats/           # 시나리오 6: 첫 성공 축하
├── repository/
│   ├── entity/
│   │   └── EmailLog.java              # 이메일 로그 엔터티
│   └── EmailLogRepository.java         # 비관적 락 포함
├── service/
│   ├── SesEmailSender.java             # AWS SES 이메일 발송
│   ├── EmailLogService.java            # 이메일 로그 관리 (상태 전이)
│   └── EmailContentProvider.java       # 시나리오별 이메일 내용 제공
├── dto/
│   ├── EmailTargetDto.java             # 발송 대상 DTO
│   └── EmailEventMessage.java          # SQS 메시지 DTO
└── constant/
    ├── TargetGroup.java                # target_group 상수
    └── EmailLogStatus.java             # 이메일 상태 상수 (QUEUED/PROCESSING/SENT/FAILED)
```

---

## 배치 시나리오

| # | Job명 | target_group | 조건 |
|---|-------|--------------|------|
| 1 | firstEventReminderJob | first_event_reminder | 가입 후 2일간 이벤트 0개 |
| 2 | dormantReturnJob | dormant_return | 30일 이상 미접속 |
| 3 | vipThanksJob | vip_thanks | 이벤트 5개 이상 생성 |
| 4 | eventCompletionJob | event_completion | 이벤트 생성 후 7일간 미확정 |
| 5 | participantToHostJob | participant_to_host | 참여만, 이벤트 생성 0개 (7일 경과) |
| 6 | firstConfirmCongratsJob | first_confirm_congrats | 첫 이벤트 확정 후 1일 |

### 발송 흐름 (스케줄 배치)

```
Reader (JdbcPagingItemReader)  →  Writer (SES 발송 + email_logs INSERT)
   조건 쿼리로 대상 조회             EmailLogWriter (공통)
   + NOT EXISTS 중복 체크             SesEmailSender → AWS SES
                                     EmailLogService → email_logs (SENT/FAILED)
```

### 발송 흐름 (SQS 이벤트)

```
SQS Message → EmailEventListener → tryClaimForSending (QUEUED→PROCESSING, FOR UPDATE)
                                  → SesEmailSender → AWS SES
                                  → updateStatus (PROCESSING→SENT/FAILED)
```

---

## 코딩 컨벤션

### 1. DB 상태값은 VARCHAR 저장, 앱에서 상수 관리
```java
// EmailLogStatus: QUEUED, PROCESSING, SENT, FAILED
@Column(name = "status", nullable = false, length = 20)
private String status;
```

### 2. 배치 Reader는 JDBC Paging 사용
```java
JdbcPagingItemReader<EmailTargetDto> reader = new JdbcPagingItemReaderBuilder<>()
    .dataSource(dataSource)
    .selectClause("SELECT ...")
    .fromClause("FROM ...")
    .whereClause("WHERE ...")
    .sortKeys(Map.of("u.users_id", Order.ASCENDING))
    .build();
```

### 3. 중복 발송 방지
- 스케줄 배치: Reader 쿼리에 `NOT EXISTS` 포함
- SQS 이벤트: 비관적 락 `SELECT ... FOR UPDATE` + 상태 전이

### 4. 시간대
- `LocalDateTime.now(ZoneId.of("Asia/Seoul"))` 사용 (KST 기준)

### 5. 보안
- 에러 로그에 이메일 주소 마스킹 (`sanitizeErrorMessage`)
- SQS 메시지 검증 (contentType 허용목록, 필드 길이 제한)
- AWS 자격증명: 환경변수 `AWS_ACCESS_KEY_ID`/`AWS_SECRET_ACCESS_KEY` (빈 문자열 기본값 없음)

---

## DDL / 인덱스

```sql
CREATE INDEX idx_email_logs_user_target ON email_logs (user_id, target_group);
CREATE INDEX idx_events_confirmed_at ON events (confirmed_at);
```

마이그레이션 DDL: `docs/sql/batch-migration.sql`
전체 DDL: `docs/sql/all-tables-ddl.sql`

---

## 관련 프로젝트

- **onetime-backend** (메인 API 서버): 이벤트 CRUD, 유저 관리, SQS 이메일 이벤트 발행
- **설계 문서**: `docs/plans/26-02-05-email-batch-design.md`
- **SQS 아키텍처**: `docs/plans/26-02-09-sqs-email-architecture.md`
- **아키텍처**: `docs/ARCHITECTURE.md`
- **마이그레이션 DDL**: `docs/sql/batch-migration.sql`
- **중복 방지 설계**: 백엔드 `docs/design/email-batch-deduplication.md`

---

## 문서화 규칙

1. **새 기능 구현 전**: `docs/design/` 에 설계 문서 작성 후 검토
2. **기능 구현 완료 후**: `docs/features/` 에 기능 명세 이동 또는 작성
3. **DB 스키마 변경 시**: `docs/sql/` 에 DDL 스크립트 보관

### docs 파일명 컨벤션

`yy-mm-dd-{설명}.md` — 예: `26-03-03-system-architecture.md`
- 설명은 다른 문서와 구분될 정도로 구체적으로 작명
- `docs/plans/` 하위도 동일 컨벤션 적용
- 단, `docs/ARCHITECTURE.md`는 제외하며 업데이트 시에도 네이밍을 그대로 유지

---

## 선행 작업 (백엔드)

- events 테이블: `confirmed_at DATETIME(6)` 컬럼 추가 (진행 중)
- `confirmed_schedule_id`: 미정 (테이블 구조 변경 가능성)
- Status enum에 `CONFIRMED` 추가
- `@SQLRestriction` 수정 (CONFIRMED도 조회되도록)
- MySQL ENUM → VARCHAR 마이그레이션 (별도 진행 중)
