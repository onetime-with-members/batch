package server.onetime.batch.listener;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import io.awspring.cloud.sqs.annotation.SqsListener;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import server.onetime.batch.constant.EmailLogStatus;
import server.onetime.batch.dto.EmailEventMessage;
import server.onetime.batch.service.EmailLogService;
import server.onetime.batch.service.SesEmailSender;

@Component
@RequiredArgsConstructor
@Slf4j
public class EmailEventListener {

    private final SesEmailSender sesEmailSender;
    private final EmailLogService emailLogService;

    private static final int MAX_SUBJECT_LENGTH = 500;
    private static final int MAX_CONTENT_LENGTH = 100_000;
    private static final java.util.Set<String> ALLOWED_CONTENT_TYPES = java.util.Set.of("HTML", "TEXT");

    @SqsListener(queueNames = "${aws.sqs.email-queue-name}")
    public void onMessage(EmailEventMessage message) {
        if (message.recipients() == null || message.recipients().isEmpty()) {
            log.warn("[SQS] 수신자 없는 메시지 스킵 - targetGroup: {}", message.targetGroup());
            return;
        }
        if (message.subject() == null || message.content() == null) {
            log.warn("[SQS] 필수 필드 누락 메시지 스킵 - targetGroup: {}", message.targetGroup());
            return;
        }
        if (message.contentType() != null && !ALLOWED_CONTENT_TYPES.contains(message.contentType().toUpperCase())) {
            log.warn("[SQS] 허용되지 않는 contentType 스킵 - contentType: {}", message.contentType());
            return;
        }
        if (message.subject().length() > MAX_SUBJECT_LENGTH || message.content().length() > MAX_CONTENT_LENGTH) {
            log.warn("[SQS] 필드 길이 초과 메시지 스킵 - targetGroup: {}", message.targetGroup());
            return;
        }

        log.info("[SQS] 메시지 수신 - targetGroup: {}, recipients: {}명",
                message.targetGroup(), message.recipients().size());

        List<Long> failedIds = new ArrayList<>();

        for (EmailEventMessage.Recipient recipient : message.recipients()) {
            try {
                if (!emailLogService.tryClaimForSending(recipient.emailLogId())) {
                    log.warn("[SQS] 이미 처리 중/완료 메시지 스킵 - emailLogId: {}", recipient.emailLogId());
                    continue;
                }

                sesEmailSender.send(
                        recipient.email(),
                        message.subject(),
                        message.content(),
                        message.contentType()
                );

                emailLogService.updateStatus(recipient.emailLogId(), EmailLogStatus.SENT, null);
                log.info("[SQS] 발송 성공 - emailLogId: {}", recipient.emailLogId());

            } catch (Exception e) {
                String sanitizedMessage = sanitizeErrorMessage(e.getMessage());
                log.error("[SQS] 발송 실패 - emailLogId: {}, 사유: {}",
                        recipient.emailLogId(), sanitizedMessage);
                emailLogService.updateStatus(recipient.emailLogId(), EmailLogStatus.FAILED, truncate(sanitizedMessage, 500));
                failedIds.add(recipient.emailLogId());
            }
        }

        if (!failedIds.isEmpty()) {
            throw new RuntimeException(
                    "[SQS] 일부 발송 실패 - failedIds: " + failedIds + ", SQS 재시도 필요");
        }
    }

    private String truncate(String text, int maxLength) {
        if (text == null) return null;
        return text.length() > maxLength ? text.substring(0, maxLength) : text;
    }

    private String sanitizeErrorMessage(String message) {
        if (message == null) return null;
        return message.replaceAll("[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}", "[MASKED_EMAIL]");
    }
}
