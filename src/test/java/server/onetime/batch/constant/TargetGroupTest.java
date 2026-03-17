package server.onetime.batch.constant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("TargetGroup 상수 테스트")
class TargetGroupTest {

    @Test
    @DisplayName("6개 target_group 상수가 올바른 값을 가진다")
    void shouldHaveCorrectValues() {
        assertThat(TargetGroup.FIRST_EVENT_REMINDER).isEqualTo("first_event_reminder");
        assertThat(TargetGroup.DORMANT_RETURN).isEqualTo("dormant_return");
        assertThat(TargetGroup.VIP_THANKS).isEqualTo("vip_thanks");
        assertThat(TargetGroup.EVENT_COMPLETION).isEqualTo("event_completion");
        assertThat(TargetGroup.PARTICIPANT_TO_HOST).isEqualTo("participant_to_host");
        assertThat(TargetGroup.FIRST_CONFIRM_CONGRATS).isEqualTo("first_confirm_congrats");
    }

    @Test
    @DisplayName("모든 상수가 snake_case 형식이다")
    void shouldBeSnakeCase() {
        String[] groups = {
                TargetGroup.FIRST_EVENT_REMINDER,
                TargetGroup.DORMANT_RETURN,
                TargetGroup.VIP_THANKS,
                TargetGroup.EVENT_COMPLETION,
                TargetGroup.PARTICIPANT_TO_HOST,
                TargetGroup.FIRST_CONFIRM_CONGRATS
        };

        for (String group : groups) {
            assertThat(group).matches("[a-z_]+");
        }
    }

    @Test
    @DisplayName("유틸리티 클래스는 인스턴스 생성이 불가능하다")
    void shouldNotBeInstantiable() throws Exception {
        Constructor<TargetGroup> constructor = TargetGroup.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        assertThatThrownBy(constructor::newInstance)
                .isInstanceOf(InvocationTargetException.class)
                .hasCauseInstanceOf(UnsupportedOperationException.class);
    }
}
