package server.onetime.batch.service;

import org.springframework.stereotype.Component;

import server.onetime.batch.constant.TargetGroup;

/**
 * 스케줄 Job용 이메일 제목/내용 제공
 * 현재는 하드코딩, 향후 DB 템플릿 조회로 전환 가능
 */
@Component
public class EmailContentProvider {

    public String getSubject(String targetGroup, String nickname) {
        String name = nickname != null ? nickname : "회원";
        return switch (targetGroup) {
            case TargetGroup.FIRST_EVENT_REMINDER -> name + "님, 첫 이벤트를 만들어보세요!";
            case TargetGroup.DORMANT_RETURN -> name + "님, 다시 만나서 반가워요!";
            case TargetGroup.VIP_THANKS -> name + "님, OneTime을 사랑해주셔서 감사합니다!";
            case TargetGroup.EVENT_COMPLETION -> name + "님, 이벤트 일정을 확정해보세요!";
            case TargetGroup.PARTICIPANT_TO_HOST -> name + "님, 직접 이벤트를 만들어보세요!";
            case TargetGroup.FIRST_CONFIRM_CONGRATS -> name + "님, 첫 이벤트 확정을 축하합니다!";
            default -> "OneTime 알림";
        };
    }

    public String getContent(String targetGroup, String nickname) {
        String name = nickname != null ? nickname : "회원";
        return switch (targetGroup) {
            case TargetGroup.FIRST_EVENT_REMINDER -> buildHtml(name, "아직 이벤트를 만들지 않으셨네요. 지금 바로 첫 이벤트를 만들어보세요!");
            case TargetGroup.DORMANT_RETURN -> buildHtml(name, "오랜만이에요! OneTime에서 새로운 일정을 조율해보세요.");
            case TargetGroup.VIP_THANKS -> buildHtml(name, "많은 이벤트를 만들어주셔서 감사합니다. 앞으로도 좋은 서비스를 제공하겠습니다.");
            case TargetGroup.EVENT_COMPLETION -> buildHtml(name, "생성하신 이벤트의 일정이 아직 확정되지 않았어요. 참여자 현황을 확인해보세요!");
            case TargetGroup.PARTICIPANT_TO_HOST -> buildHtml(name, "이벤트에 참여해주셨네요! 이번엔 직접 이벤트를 만들어 일정을 조율해보세요.");
            case TargetGroup.FIRST_CONFIRM_CONGRATS -> buildHtml(name, "첫 이벤트 일정이 확정되었습니다! 축하드려요.");
            default -> buildHtml(name, "OneTime에서 알림이 있습니다.");
        };
    }

    private String buildHtml(String nickname, String body) {
        String safeNickname = escapeHtml(nickname);
        return "<div style=\"font-family: sans-serif; padding: 20px;\">"
                + "<h2>안녕하세요, " + safeNickname + "님!</h2>"
                + "<p>" + body + "</p>"
                + "<br><p>- OneTime 팀</p>"
                + "</div>";
    }

    private String escapeHtml(String input) {
        if (input == null) return "";
        return input.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
