package server.onetime.batch.dto;

import java.util.List;

/**
 * SQS 메시지 DTO (백엔드 EmailEventMessage와 동일 구조)
 * 백엔드가 SQS에 발행하는 메시지를 배치에서 소비
 */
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
