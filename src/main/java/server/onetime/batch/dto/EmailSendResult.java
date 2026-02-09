package server.onetime.batch.dto;

/**
 * 이메일 발송 결과 DTO
 * 백엔드 API 호출 결과
 */
public record EmailSendResult(
        String targetGroup,
        int count,
        boolean success,
        String errorMessage
) {
}
