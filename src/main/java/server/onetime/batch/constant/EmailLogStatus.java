package server.onetime.batch.constant;

/**
 * 이메일 발송 상태 상수
 * 백엔드 EmailLogStatus enum과 동일한 값 유지
 */
public final class EmailLogStatus {
    private EmailLogStatus() {
        throw new UnsupportedOperationException("유틸리티 클래스는 인스턴스화할 수 없습니다");
    }

    public static final String QUEUED = "QUEUED";
    public static final String PROCESSING = "PROCESSING";
    public static final String SENT = "SENT";
    public static final String FAILED = "FAILED";
}
