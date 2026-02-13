package server.onetime.batch.jobs.common;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.batch.item.Chunk;
import org.springframework.batch.item.ItemWriter;

import server.onetime.batch.constant.TargetGroup;
import server.onetime.batch.dto.EmailSendResult;
import server.onetime.batch.dto.EmailTargetDto;
import server.onetime.batch.service.EmailSendService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ExtendWith(MockitoExtension.class)
@DisplayName("EmailLogWriter 단위 테스트")
class EmailLogWriterTest {

    @Mock
    private EmailSendService emailSendService;

    @InjectMocks
    private EmailLogWriter emailLogWriter;

    @Nested
    @DisplayName("create() 메서드")
    class CreateMethod {

        @Test
        @DisplayName("create()로 생성한 Writer가 EmailSendService.send()를 호출한다")
        void create_callsSend() throws Exception {
            // given
            String targetGroup = TargetGroup.FIRST_EVENT_REMINDER;
            ItemWriter<EmailTargetDto> writer = emailLogWriter.create(targetGroup);

            List<EmailTargetDto> items = List.of(
                    new EmailTargetDto(1L, "user1@example.com", "사용자1"),
                    new EmailTargetDto(2L, "user2@example.com", "사용자2"),
                    new EmailTargetDto(3L, "user3@example.com", "사용자3")
            );
            Chunk<EmailTargetDto> chunk = new Chunk<>(items);

            when(emailSendService.send(items, targetGroup))
                    .thenReturn(new EmailSendResult(targetGroup, 3, true, null));

            // when
            writer.write(chunk);

            // then
            @SuppressWarnings("unchecked")
            ArgumentCaptor<List<EmailTargetDto>> captor = ArgumentCaptor.forClass(List.class);
            verify(emailSendService, times(1)).send(captor.capture(), eq(targetGroup));

            List<EmailTargetDto> captured = captor.getValue();
            assertThat(captured).hasSize(3);
            assertThat(captured.get(0).userId()).isEqualTo(1L);
            assertThat(captured.get(1).email()).isEqualTo("user2@example.com");
            assertThat(captured.get(2).nickname()).isEqualTo("사용자3");
        }

        @Test
        @DisplayName("빈 chunk를 write하면 빈 리스트로 send()를 호출한다")
        void create_emptyChunk() throws Exception {
            // given
            String targetGroup = TargetGroup.DORMANT_RETURN;
            ItemWriter<EmailTargetDto> writer = emailLogWriter.create(targetGroup);

            Chunk<EmailTargetDto> emptyChunk = new Chunk<>(List.of());

            when(emailSendService.send(List.of(), targetGroup))
                    .thenReturn(new EmailSendResult(targetGroup, 0, true, null));

            // when
            writer.write(emptyChunk);

            // then
            verify(emailSendService, times(1)).send(List.of(), targetGroup);
        }

        @Test
        @DisplayName("서로 다른 targetGroup으로 별도의 Writer를 생성할 수 있다")
        void create_differentTargetGroups() throws Exception {
            // given
            ItemWriter<EmailTargetDto> writer1 = emailLogWriter.create(TargetGroup.VIP_THANKS);
            ItemWriter<EmailTargetDto> writer2 = emailLogWriter.create(TargetGroup.EVENT_COMPLETION);

            List<EmailTargetDto> items = List.of(
                    new EmailTargetDto(1L, "user@example.com", "유저")
            );

            when(emailSendService.send(items, TargetGroup.VIP_THANKS))
                    .thenReturn(new EmailSendResult(TargetGroup.VIP_THANKS, 1, true, null));
            when(emailSendService.send(items, TargetGroup.EVENT_COMPLETION))
                    .thenReturn(new EmailSendResult(TargetGroup.EVENT_COMPLETION, 1, true, null));

            // when
            writer1.write(new Chunk<>(items));
            writer2.write(new Chunk<>(items));

            // then
            verify(emailSendService).send(items, TargetGroup.VIP_THANKS);
            verify(emailSendService).send(items, TargetGroup.EVENT_COMPLETION);
        }

        @Test
        @DisplayName("발송 실패 시 RuntimeException을 throw한다")
        void create_throwsOnFailure() {
            // given
            String targetGroup = TargetGroup.FIRST_EVENT_REMINDER;
            ItemWriter<EmailTargetDto> writer = emailLogWriter.create(targetGroup);

            List<EmailTargetDto> items = List.of(
                    new EmailTargetDto(1L, "user@example.com", "유저")
            );
            Chunk<EmailTargetDto> chunk = new Chunk<>(items);

            when(emailSendService.send(items, targetGroup))
                    .thenReturn(new EmailSendResult(targetGroup, 1, false, "Connection refused"));

            // when & then
            assertThatThrownBy(() -> writer.write(chunk))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessageContaining("이메일 발송 실패")
                    .hasMessageContaining("Connection refused");
        }
    }
}
