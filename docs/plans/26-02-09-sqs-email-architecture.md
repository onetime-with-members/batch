# SQS 기반 이메일 아키텍처 설계안

**작성일**: 2026-02-09
**버전**: 3.0 (수정: 백엔드 실제 구현 기준 최신화)
**최종 수정일**: 2026-02-13

---

## 1. 핵심 방향

**배치가 이메일 발송의 단일 책임자**가 된다.

- 배치: SES 직접 발송 + email_logs 상태 업데이트 + SQS 소비
- 백엔드: email_logs QUEUED 저장 + SQS에 이벤트 발행만
- SQS: 백엔드 → 배치 간 비동기 브릿지

---

## 2. 아키텍처

### 2.1 전체 구조

```
┌─────────────────────────────────────────────────────────┐
│                       Batch                              │
│                                                          │
│  ┌──────────────────┐    ┌─────────────────────┐        │
│  │ 스케줄 Job (6개)  │    │ @SqsListener        │        │
│  │ 매일 9시 DB 조회  │    │ 백엔드 이벤트 소비   │        │
│  └────────┬─────────┘    └──────────┬──────────┘        │
│           │                         │                    │
│           └────────┬────────────────┘                    │
│                    ▼                                     │
│           ┌────────────────┐                             │
│           │ SES 이메일 발송 │                             │
│           │ email_logs 업데이트│                           │
│           └────────────────┘                             │
└─────────────────────────────────────────────────────────┘

┌──────────────────┐    ┌──────────┐    ┌──────────────────┐
│     Backend      │ →  │   SQS    │ →  │      Batch       │
│ QUEUED 저장      │    │  큐 적재  │    │  소비 + SES 발송  │
│ + SQS 발행      │    │          │    │  + SENT/FAILED    │
└──────────────────┘    └──────────┘    └──────────────────┘
```

### 2.2 두 가지 흐름

| 흐름 | 트리거 | 경로 |
|------|--------|------|
| **스케줄 기반** | 매일 9시 cron | DB 조회 → SES 발송 → email_logs 저장 |
| **이벤트 기반** | 백엔드 이벤트 | 백엔드(QUEUED 저장 + SQS 발행) → @SqsListener → SES 발송 → email_logs SENT 업데이트 |

### 2.3 이벤트 기반 사용 예시

| 백엔드 API | 동작 | 배치 처리 |
|------------|------|-----------|
| `POST /admin/email/send` | email_logs QUEUED 저장 → SQS 발행 | recipients 순회 → SES 발송 → SENT 업데이트 |
| `POST /admin/email/send-test` | 관리자 본인에게 테스트 발송 | 동일 |
| `POST /admin/email/send-to-group` | 마케팅 그룹 대상 일괄 발송 | 동일 |

---

## 3. SQS 큐 설계

### 3.1 큐 구성

| 큐 | 이름 | 타입 | 용도 |
|----|------|------|------|
| Main | `onetime-email-queue` | Standard | 이메일 발송 요청 |
| DLQ | `onetime-email-dlq` | Standard | 3회 실패 메시지 보관 |

### 3.2 큐 설정

```
onetime-email-queue:
  VisibilityTimeout: 60초
  MessageRetention: 4일 (345,600초)
  ReceiveMessageWaitTime: 20초 (Long Polling)
  MaxReceiveCount: 3 (3회 실패 → DLQ)

onetime-email-dlq:
  MessageRetention: 14일 (1,209,600초)
```

### 3.3 메시지 형식 (백엔드 실제 구현 기준)

```json
{
  "subject": "환영합니다!",
  "content": "<h1>OneTime에 오신 걸 환영합니다</h1>",
  "contentType": "HTML",
  "targetGroup": "welcome",
  "recipients": [
    {
      "emailLogId": 1001,
      "email": "user1@example.com",
      "userId": 12345,
      "name": "홍길동",
      "nickname": "길동이"
    },
    {
      "emailLogId": 1002,
      "email": "user2@example.com",
      "userId": 12346,
      "name": "김철수",
      "nickname": "철수"
    }
  ],
  "requestedAt": "2026-02-09T14:30:00"
}
```

| 필드 | 필수 | 설명 |
|------|------|------|
| `subject` | O | 이메일 제목 (백엔드에서 항상 포함) |
| `content` | O | 이메일 본문 (백엔드에서 항상 포함) |
| `contentType` | X | TEXT 또는 HTML (기본 TEXT) |
| `targetGroup` | X | 중복 방지 및 로깅용 (null 가능) |
| `recipients` | O | 수신자 리스트 |
| `recipients[].emailLogId` | O | 백엔드가 미리 저장한 email_logs PK |
| `recipients[].email` | O | 수신자 이메일 |
| `recipients[].userId` | O | 사용자 ID |
| `recipients[].name` | X | 사용자 이름 |
| `recipients[].nickname` | X | 닉네임 |
| `requestedAt` | O | 요청 시각 (디버깅용) |

> **설계 문서 v2.0과의 차이점**:
> - v2.0은 1메시지=1수신자 구조였으나, 실제 백엔드는 **1메시지=N명 recipients 리스트** 구조
> - `type` 필드 없음 → `targetGroup`으로 용도 구분
> - `subject`/`content`는 항상 포함 (템플릿 조회 불필요)
> - `emailLogId`가 포함됨 → 배치는 새로 INSERT가 아닌 **기존 로그 상태 업데이트**

### 3.4 재시도 정책

```
1차 실패 → 60초 후 재시도
2차 실패 → 60초 후 재시도
3차 실패 → DLQ 이동
```

재시도 대상: SES 일시 오류, 네트워크 타임아웃
재시도 안 함: 잘못된 이메일 주소 → email_logs FAILED 업데이트 후 정상 ack

---

## 4. 배치 변경점

### 4.1 의존성 추가

```gradle
dependencies {
    // 기존 유지
    implementation 'org.springframework.boot:spring-boot-starter-batch'
    implementation 'org.springframework.boot:spring-boot-starter-data-jpa'

    // 제거
    // implementation 'org.springframework.boot:spring-boot-starter-web'  // RestClient 불필요
    // implementation 'org.springframework.boot:spring-boot-starter-mail' // SMTP 불필요

    // 추가
    implementation platform('software.amazon.awssdk:bom:2.25.30')
    implementation 'software.amazon.awssdk:ses'                    // SES 직접 발송
    implementation 'software.amazon.awssdk:sqs'                    // SQS 메시지 수신
    implementation 'io.awspring.cloud:spring-cloud-aws-starter-sqs:3.2.0'  // @SqsListener
}
```

### 4.2 새로 추가되는 클래스

```
src/main/java/server/onetime/batch/
├── config/
│   ├── AwsConfig.java             ← NEW: AWS 공통 자격증명
│   ├── SesConfig.java             ← NEW: SES 클라이언트 빈
│   └── SqsConfig.java            ← NEW: SQS 설정
├── listener/
│   └── EmailEventListener.java    ← NEW: @SqsListener (SQS 소비)
├── service/
│   ├── SesEmailSender.java        ← NEW: SES 직접 발송
│   └── EmailLogService.java       ← NEW: email_logs 상태 업데이트
└── dto/
    └── EmailEventMessage.java     ← NEW: SQS 메시지 DTO (백엔드와 동일 구조)
```

### 4.3 변경/제거되는 클래스

| 클래스 | 변경 내용 |
|--------|----------|
| `EmailLogWriter.java` | RestClient 호출 → SES 직접 발송 + email_logs 직접 저장 |
| `EmailSendService.java` | **제거** (RestClient 기반이므로 불필요) |
| `EmailContentProvider.java` | **제거** (하드코딩 → DB 템플릿 조회로 전환) |

### 4.4 EmailEventMessage DTO (백엔드와 동일 구조)

```java
public record EmailEventMessage(
        String subject,
        String content,
        String contentType,
        String targetGroup,
        List<Recipient> recipients,
        String requestedAt
) {
    public record Recipient(
            Long emailLogId,
            String email,
            Long userId,
            String name,
            String nickname
    ) {}
}
```

### 4.5 EmailEventListener (SQS Consumer)

```java
@Component
@RequiredArgsConstructor
@Slf4j
public class EmailEventListener {

    private final SesEmailSender sesEmailSender;
    private final EmailLogService emailLogService;

    @SqsListener("${aws.sqs.email-queue-name}")
    public void onMessage(EmailEventMessage message) {
        log.info("[SQS] 메시지 수신 - targetGroup: {}, recipients: {}명",
                message.targetGroup(), message.recipients().size());

        for (EmailEventMessage.Recipient recipient : message.recipients()) {
            try {
                // 멱등성 체크: 이미 SENT 상태면 스킵
                if (emailLogService.isAlreadySent(recipient.emailLogId())) {
                    log.warn("[SQS] 이미 발송된 메시지 스킵 - emailLogId: {}", recipient.emailLogId());
                    continue;
                }

                sesEmailSender.send(
                        recipient.email(),
                        message.subject(),
                        message.content(),
                        message.contentType()
                );

                emailLogService.updateStatus(recipient.emailLogId(), "SENT", null);
                log.info("[SQS] 발송 성공 - emailLogId: {}", recipient.emailLogId());

            } catch (Exception e) {
                log.error("[SQS] 발송 실패 - emailLogId: {}, 사유: {}",
                        recipient.emailLogId(), e.getMessage());
                emailLogService.updateStatus(recipient.emailLogId(), "FAILED", e.getMessage());
            }
        }
    }
}
```

> **핵심 변경점**:
> - recipients 리스트를 순회하며 개별 발송
> - emailLogId로 기존 QUEUED 로그를 SENT/FAILED로 **업데이트** (새 INSERT 아님)
> - 멱등성 체크: SQS 재시도 시 이미 SENT인 건은 재발송하지 않음
> - subject/content는 메시지에 항상 포함되므로 템플릿 조회 불필요

### 4.6 SesEmailSender

```java
@Component
@RequiredArgsConstructor
@Slf4j
public class SesEmailSender {

    private final SesClient sesClient;

    @Value("${aws.ses.from-email:no-reply@onetime-with-members.com}")
    private String fromEmail;

    @Value("${aws.ses.rate-limit-delay-ms:100}")
    private long rateLimitDelayMs;

    public void send(String to, String subject, String content, String contentType) {
        Body body;
        if ("HTML".equalsIgnoreCase(contentType)) {
            body = Body.builder()
                .html(Content.builder().charset("UTF-8").data(content).build())
                .build();
        } else {
            body = Body.builder()
                .text(Content.builder().charset("UTF-8").data(content).build())
                .build();
        }

        SendEmailRequest request = SendEmailRequest.builder()
            .source(fromEmail)
            .destination(Destination.builder().toAddresses(to).build())
            .message(Message.builder()
                .subject(Content.builder().charset("UTF-8").data(subject).build())
                .body(body)
                .build())
            .build();

        sesClient.sendEmail(request);

        if (rateLimitDelayMs > 0) {
            try { Thread.sleep(rateLimitDelayMs); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
    }
}
```

### 4.7 EmailLogService (상태 업데이트)

```java
@Service
@RequiredArgsConstructor
@Slf4j
public class EmailLogService {

    private final EmailLogRepository emailLogRepository;

    @Transactional
    public void updateStatus(Long emailLogId, String status, String errorMessage) {
        emailLogRepository.findById(emailLogId).ifPresentOrElse(
            emailLog -> {
                emailLog.updateStatus(status, errorMessage);
                log.debug("[EmailLog] 상태 업데이트 - id: {}, status: {}", emailLogId, status);
            },
            () -> log.warn("[EmailLog] 로그를 찾을 수 없음 - id: {}", emailLogId)
        );
    }

    @Transactional(readOnly = true)
    public boolean isAlreadySent(Long emailLogId) {
        return emailLogRepository.findById(emailLogId)
                .map(log -> "SENT".equals(log.getStatus()))
                .orElse(false);
    }
}
```

### 4.8 EmailLogWriter 변경 (스케줄 Job용)

**AS-IS**: 백엔드 API 호출
```java
EmailSendResult result = emailSendService.send(targets, targetGroup);
```

**TO-BE**: SES 직접 발송 + email_logs 저장
```java
public ItemWriter<EmailTargetDto> create(String targetGroup) {
    return chunk -> {
        List<EmailTargetDto> targets = chunk.getItems();
        log.info("[{}] 이메일 발송 시작 - {}건", targetGroup, targets.size());

        for (EmailTargetDto target : targets) {
            try {
                String subject = emailContentProvider.getSubject(targetGroup, target.nickname());
                String content = emailContentProvider.getContent(targetGroup, target.nickname());

                sesEmailSender.send(target.email(), subject, content, "HTML");
                emailLogService.save(target, targetGroup, "SENT", null);

            } catch (Exception e) {
                log.error("[{}] 발송 실패 - userId: {}, 사유: {}",
                    targetGroup, target.userId(), e.getMessage());
                emailLogService.save(target, targetGroup, "FAILED", e.getMessage());
            }
        }
    };
}
```

### 4.9 application 설정 추가

```yaml
# application.yml (공통)
aws:
  ses:
    region: ${AWS_SES_REGION:ap-northeast-2}
    from-email: ${AWS_SES_FROM_EMAIL:no-reply@onetime-with-members.com}
    rate-limit-delay-ms: 100
  sqs:
    region: ${AWS_SQS_REGION:ap-northeast-2}
    email-queue-name: ${AWS_SQS_EMAIL_QUEUE_NAME:}

spring:
  cloud:
    aws:
      credentials:
        access-key: ${AWS_ACCESS_KEY:}
        secret-key: ${AWS_SECRET_KEY:}
      region:
        static: ap-northeast-2

# application-local.yml
aws:
  sqs:
    email-queue-name: ""  # 로컬에서는 SQS Listener 비활성화

# application-dev.yml
aws:
  sqs:
    email-queue-name: ${AWS_SQS_EMAIL_QUEUE_NAME}
```

---

## 5. 백엔드 변경점 (완료)

> Phase 3은 이미 백엔드에서 구현 완료됨. 아래는 실제 구현 내용 기록.

### 5.1 구현 완료 항목

| 항목 | 파일 | 상태 |
|------|------|------|
| SQS 설정 | `SqsConfig.java` | 완료 |
| SQS 메시지 발행 | `EmailEventPublisher.java` | 완료 |
| 메시지 DTO | `EmailEventMessage.java` | 완료 |
| 이메일 API → SQS 전환 | `EmailService.java` | 완료 |
| QUEUED 상태 추가 | `EmailLogStatus.java` | 완료 |
| SES 발송 로직 제거 | `SesConfig.java`, `EmailService` | 완료 |
| SES 의존성 제거 | `build.gradle` | 완료 |

### 5.2 백엔드 이메일 발송 흐름 (현재)

```
1. AdminEmailController → EmailService.sendEmail() / sendTestEmail() / sendToMarketingGroup()
2. EmailService: email_logs에 QUEUED 상태로 INSERT (emailLogId 확보)
3. EmailService: EmailEventMessage 생성 (recipients 리스트에 emailLogId 포함)
4. EmailEventPublisher: JSON 직렬화 → SQS sendMessage
5. API 즉시 응답 (비동기)
```

### 5.3 백엔드 EmailLogStatus (실제)

```java
public enum EmailLogStatus {
    QUEUED,      // SQS 발행 완료
    SENT,        // 발송 성공 (배치에서 업데이트)
    FAILED,      // 발송 실패 (배치에서 업데이트)
    DELIVERED,   // 전달 완료
    BOUNCED,     // 반송
    COMPLAINED,  // 스팸 신고
    OPENED,      // 열람
    CLICKED      // 클릭
}
```

### 5.4 유지 대상

| 유지 항목 | 이유 |
|-----------|------|
| 템플릿 CRUD | 어드민 대시보드 기능 |
| 이메일 로그 조회 | 어드민 대시보드 기능 (DB 읽기만) |
| 이메일 통계 조회 | 어드민 대시보드 기능 (DB 읽기만) |

---

## 6. 실패 처리

### 6.1 스케줄 Job 실패

```
Reader → Writer에서 발송 실패
  → email_logs에 FAILED 저장
  → 다음 대상으로 계속 진행 (chunk 실패 아님)
  → 실패 건은 로그에 기록
```

개별 발송 실패가 전체 Job을 중단시키지 않음.

### 6.2 SQS 이벤트 실패

```
@SqsListener에서 발송 실패
  ├─ 잘못된 이메일 → FAILED 업데이트, 정상 ack (재시도 불필요)
  └─ SES 일시 오류 → FAILED 업데이트, 예외 throw
      → SQS 자동 재시도 (60초 후)
      → 재시도 시 멱등성 체크 (이미 SENT면 스킵)
      → 3회 실패 → DLQ 이동
```

### 6.3 DLQ 처리

```
DLQ 메시지 1개 이상 → CloudWatch Alarm → (선택) Slack 알림
  → 수동 확인 후 재처리 or 폐기
```

---

## 7. IAM 권한

### 7.1 배치 서버

```json
{
  "Statement": [
    {
      "Effect": "Allow",
      "Action": ["ses:SendEmail", "ses:SendRawEmail"],
      "Resource": "*"
    },
    {
      "Effect": "Allow",
      "Action": ["sqs:ReceiveMessage", "sqs:DeleteMessage", "sqs:GetQueueAttributes"],
      "Resource": "arn:aws:sqs:ap-northeast-2:ACCOUNT_ID:onetime-email-queue"
    }
  ]
}
```

### 7.2 백엔드 서버

```json
{
  "Statement": [
    {
      "Effect": "Allow",
      "Action": ["sqs:SendMessage"],
      "Resource": "arn:aws:sqs:ap-northeast-2:ACCOUNT_ID:onetime-email-queue"
    }
  ]
}
```

---

## 8. 인프라 설정

### 8.1 AWS Console에서 SQS 생성

**Main Queue**
1. SQS → Create Queue
2. Name: `onetime-email-queue`
3. Type: Standard
4. Visibility Timeout: 60초
5. Message Retention: 4일
6. Receive Message Wait Time: 20초
7. Dead-letter queue: `onetime-email-dlq` (Max Receives: 3)

**DLQ**
1. Name: `onetime-email-dlq`
2. Type: Standard
3. Message Retention: 14일

---

## 9. 마이그레이션 계획

### Phase 1: 배치에 SES + SQS 추가 (현재 진행)

1. `build.gradle`에 AWS SES/SQS SDK 추가
2. `AwsConfig.java` 생성 (공통 자격증명)
3. `SesConfig.java` 생성 (SES 클라이언트 빈)
4. `SqsConfig.java` 생성 (SQS 설정)
5. `SesEmailSender.java` 생성
6. `EmailLogService.java` 생성 (상태 업데이트)
7. `EmailEventMessage.java` DTO 생성 (백엔드와 동일 구조)
8. `EmailEventListener.java` 생성 (@SqsListener)
9. `EmailLogWriter.java` 수정 (RestClient → SES 직접)
10. `EmailSendService.java` 제거
11. application 설정 추가
12. 테스트

### Phase 2: 인프라 + 통합 테스트

1. AWS SQS 큐 생성 (Main + DLQ)
2. IAM 권한 설정
3. E2E 테스트: 백엔드 → SQS → 배치 → SES → email_logs
4. 스케줄 Job 정상 동작 확인
5. DLQ 시나리오 테스트

---

## 10. Rollback 전략

SQS 문제 발생 시:
1. 배치의 @SqsListener 비활성화 (설정으로 제어)
2. 백엔드에 SES 발송 로직 복원 (이전 커밋 기반)
3. SQS 메시지는 4일간 보관되므로 데이터 손실 없음

스케줄 Job은 SQS와 무관하므로 영향 없음.

---

## 11. 요약

```
Before:
  [Batch] → [Backend API] → [SES]      (스케줄)
  [Backend] → [SES]                      (개별/그룹 발송)

After:
  [Batch] → [SES]                        (스케줄 - 직접 발송)
  [Backend] → [SQS] → [Batch] → [SES]   (이벤트 기반)
```

| 항목 | 값 |
|------|-----|
| 추가 비용 | ~$0.40/월 |
| 추가 인프라 | SQS 2개 (Main + DLQ) |
| 배치 변경 | SES 추가, SQS Listener 추가, RestClient 제거 |
| 백엔드 변경 | SES 제거, SQS Publisher 추가 (완료) |
| 이메일 책임 | 배치 단일 소유 |
