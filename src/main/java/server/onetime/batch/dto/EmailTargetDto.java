package server.onetime.batch.dto;

/**
 * 이메일 발송 대상 DTO
 * Reader에서 조회한 결과를 담는 공통 DTO
 */
public record EmailTargetDto(
        Long userId,
        String email,
        String nickname
) {
}
