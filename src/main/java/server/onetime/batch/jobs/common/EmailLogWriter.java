package server.onetime.batch.jobs.common;

import java.util.List;

import org.springframework.batch.item.ItemWriter;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import server.onetime.batch.constant.EmailLogStatus;
import server.onetime.batch.dto.EmailTargetDto;
import server.onetime.batch.service.EmailContentProvider;
import server.onetime.batch.service.EmailLogService;
import server.onetime.batch.service.SesEmailSender;

/**
 * 공통 Writer 팩토리
 * targetGroup별 Writer 인스턴스 생성
 * SES 직접 발송 + email_logs 저장
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class EmailLogWriter {

    private final SesEmailSender sesEmailSender;
    private final EmailLogService emailLogService;
    private final EmailContentProvider emailContentProvider;

    public ItemWriter<EmailTargetDto> create(String targetGroup) {
        return chunk -> {
            List<EmailTargetDto> targets = chunk.getItems().stream()
                    .map(t -> (EmailTargetDto) t)
                    .toList();

            log.info("[{}] 이메일 발송 시작 - {}건", targetGroup, targets.size());

            for (EmailTargetDto target : targets) {
                String subject = emailContentProvider.getSubject(targetGroup, target.nickname());
                String content = emailContentProvider.getContent(targetGroup, target.nickname());
                try {
                    sesEmailSender.send(target.email(), subject, content, "HTML");
                    emailLogService.save(target, targetGroup, subject, content, EmailLogStatus.SENT, null);

                    log.debug("[{}] 발송 성공 - userId: {}", targetGroup, target.userId());
                } catch (Exception e) {
                    log.error("[{}] 발송 실패 - userId: {}, 사유: {}",
                            targetGroup, target.userId(), e.getMessage());
                    emailLogService.save(target, targetGroup, subject, content, EmailLogStatus.FAILED, e.getMessage());
                }
            }
        };
    }
}
