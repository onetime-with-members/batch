package server.onetime.batch.dto;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("EmailTargetDto 테스트")
class EmailTargetDtoTest {

    @Test
    @DisplayName("record 필드에 올바르게 접근할 수 있다")
    void shouldAccessRecordFields() {
        EmailTargetDto dto = new EmailTargetDto(1L, "test@example.com", "테스트유저");

        assertThat(dto.userId()).isEqualTo(1L);
        assertThat(dto.email()).isEqualTo("test@example.com");
        assertThat(dto.nickname()).isEqualTo("테스트유저");
    }

    @Test
    @DisplayName("동일한 값을 가진 record는 equals가 true이다")
    void shouldBeEqualForSameValues() {
        EmailTargetDto dto1 = new EmailTargetDto(1L, "test@example.com", "유저");
        EmailTargetDto dto2 = new EmailTargetDto(1L, "test@example.com", "유저");

        assertThat(dto1).isEqualTo(dto2);
        assertThat(dto1.hashCode()).isEqualTo(dto2.hashCode());
    }

    @Test
    @DisplayName("다른 값을 가진 record는 equals가 false이다")
    void shouldNotBeEqualForDifferentValues() {
        EmailTargetDto dto1 = new EmailTargetDto(1L, "a@example.com", "유저A");
        EmailTargetDto dto2 = new EmailTargetDto(2L, "b@example.com", "유저B");

        assertThat(dto1).isNotEqualTo(dto2);
    }

    @Test
    @DisplayName("toString()에 필드 값이 포함된다")
    void shouldContainFieldsInToString() {
        EmailTargetDto dto = new EmailTargetDto(42L, "test@example.com", "닉네임");
        String str = dto.toString();

        assertThat(str).contains("42");
        assertThat(str).contains("test@example.com");
        assertThat(str).contains("닉네임");
    }
}
