package server.onetime.batch.dto;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import server.onetime.batch.constant.TargetGroup;

@DisplayName("EmailSendResult 테스트")
class EmailSendResultTest {

    @Test
    @DisplayName("성공 결과가 올바르게 생성된다")
    void shouldCreateSuccessResult() {
        EmailSendResult result = new EmailSendResult(
                TargetGroup.FIRST_EVENT_REMINDER, 10, true, null
        );

        assertThat(result.targetGroup()).isEqualTo("first_event_reminder");
        assertThat(result.count()).isEqualTo(10);
        assertThat(result.success()).isTrue();
        assertThat(result.errorMessage()).isNull();
    }

    @Test
    @DisplayName("실패 결과가 올바르게 생성된다")
    void shouldCreateFailureResult() {
        EmailSendResult result = new EmailSendResult(
                TargetGroup.DORMANT_RETURN, 5, false, "Connection refused"
        );

        assertThat(result.targetGroup()).isEqualTo("dormant_return");
        assertThat(result.count()).isEqualTo(5);
        assertThat(result.success()).isFalse();
        assertThat(result.errorMessage()).isEqualTo("Connection refused");
    }

    @Test
    @DisplayName("count가 0인 결과를 생성할 수 있다")
    void shouldCreateZeroCountResult() {
        EmailSendResult result = new EmailSendResult(
                TargetGroup.VIP_THANKS, 0, true, null
        );

        assertThat(result.count()).isZero();
        assertThat(result.success()).isTrue();
    }
}
