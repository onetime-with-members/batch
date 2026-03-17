package server.onetime.batch.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import server.onetime.batch.constant.EmailLogStatus;
import server.onetime.batch.dto.EmailTargetDto;
import server.onetime.batch.repository.EmailLogRepository;
import server.onetime.batch.repository.entity.EmailLog;

@Service
@RequiredArgsConstructor
@Slf4j
public class EmailLogService {

    private final EmailLogRepository emailLogRepository;

    /**
     * SQS 이벤트 기반: 기존 QUEUED 로그를 SENT/FAILED로 업데이트
     */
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

    /**
     * 비관적 락으로 QUEUED 상태인 경우에만 발송 가능 표시
     * 동시 처리 시 경합 조건 방지 (SELECT ... FOR UPDATE)
     *
     * @return true: 발송 진행 가능, false: 이미 처리 중/완료
     */
    @Transactional
    public boolean tryClaimForSending(Long emailLogId) {
        return emailLogRepository.findByIdForUpdate(emailLogId)
                .map(emailLog -> {
                    if (EmailLogStatus.QUEUED.equals(emailLog.getStatus())) {
                        emailLog.updateStatus(EmailLogStatus.PROCESSING, null);
                        return true;
                    }
                    log.debug("[EmailLog] 이미 처리된 로그 - id: {}, status: {}", emailLogId, emailLog.getStatus());
                    return false;
                })
                .orElse(false);
    }

    /**
     * 스케줄 Job 기반: 새 email_logs INSERT
     */
    @Transactional
    public void save(EmailTargetDto target, String targetGroup, String subject,
                     String content, String status, String errorMessage) {
        EmailLog emailLog = EmailLog.builder()
                .userId(target.userId())
                .recipient(target.email())
                .subject(subject)
                .content(content)
                .contentType("HTML")
                .status(status)
                .errorMessage(errorMessage)
                .targetGroup(targetGroup)
                .build();
        emailLogRepository.save(emailLog);
    }
}
