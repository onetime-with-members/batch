package server.onetime.batch.jobs.common;

import java.util.List;

import org.springframework.batch.item.ItemWriter;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import server.onetime.batch.dto.EmailSendResult;
import server.onetime.batch.dto.EmailTargetDto;
import server.onetime.batch.service.EmailSendService;

/**
 * 공통 Writer 팩토리
 * targetGroup별 Writer 인스턴스 생성
 * 백엔드 send-by-template API 호출 + email_logs 저장은 백엔드 담당
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class EmailLogWriter {

    private final EmailSendService emailSendService;

    public ItemWriter<EmailTargetDto> create(String targetGroup) {
        return chunk -> {
            List<EmailTargetDto> targets = chunk.getItems().stream()
                    .map(t -> (EmailTargetDto) t)
                    .toList();

            log.info("[{}] 이메일 발송 요청 시작 - {}건", targetGroup, targets.size());

            EmailSendResult result = emailSendService.send(targets, targetGroup);

            if (!result.success()) {
                log.error("[{}] 이메일 발송 실패 - {}건, 사유: {}", targetGroup, result.count(), result.errorMessage());
                throw new RuntimeException(
                        String.format("[%s] 이메일 발송 실패: %s", targetGroup, result.errorMessage())
                );
            }

            log.info("[{}] 이메일 발송 완료 - {}건", targetGroup, result.count());
        };
    }
}
