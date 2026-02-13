package server.onetime.batch.constant;

public final class TargetGroup {
    private TargetGroup() {
        throw new UnsupportedOperationException("유틸리티 클래스는 인스턴스화할 수 없습니다");
    }

    public static final String FIRST_EVENT_REMINDER = "first_event_reminder";
    public static final String DORMANT_RETURN = "dormant_return";
    public static final String VIP_THANKS = "vip_thanks";
    public static final String EVENT_COMPLETION = "event_completion";
    public static final String PARTICIPANT_TO_HOST = "participant_to_host";
    public static final String FIRST_CONFIRM_CONGRATS = "first_confirm_congrats";
}
