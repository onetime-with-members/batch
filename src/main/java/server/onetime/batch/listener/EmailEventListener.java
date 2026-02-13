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
                log.error("[SQS] 발송 실패 - emailLogId: {}, 사유: {}",
                        recipient.emailLogId(), e.getMessage());
                emailLogService.updateStatus(recipient.emailLogId(), EmailLogStatus.FAILED, truncate(e.getMessage(), 500));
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
}
