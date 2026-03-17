package server.onetime.batch.jobs.common;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.batch.item.Chunk;
import org.springframework.batch.item.ItemWriter;

import server.onetime.batch.constant.EmailLogStatus;
import server.onetime.batch.constant.TargetGroup;
import server.onetime.batch.dto.EmailTargetDto;
import server.onetime.batch.service.EmailContentProvider;
import server.onetime.batch.service.EmailLogService;
import server.onetime.batch.service.SesEmailSender;

@ExtendWith(MockitoExtension.class)
@org.mockito.junit.jupiter.MockitoSettings(strictness = org.mockito.quality.Strictness.LENIENT)
@DisplayName("EmailLogWriter 단위 테스트")
class EmailLogWriterTest {

    @Mock
    private SesEmailSender sesEmailSender;

    @Mock
    private EmailLogService emailLogService;

    @Mock
    private EmailContentProvider emailContentProvider;

    @InjectMocks
    private EmailLogWriter emailLogWriter;

    @BeforeEach
    void setUp() {
        when(emailContentProvider.getSubject(anyString(), anyString())).thenReturn("테스트 제목");
        when(emailContentProvider.getContent(anyString(), anyString())).thenReturn("<p>테스트 내용</p>");
    }

    @Nested
    @DisplayName("create() 메서드")
    class CreateMethod {

        @Test
        @DisplayName("대상이 있으면 SES 발송 후 SENT로 email_logs를 저장한다")
        void shouldSendAndSaveWhenTargetsExist() throws Exception {
            // given
            String targetGroup = TargetGroup.FIRST_EVENT_REMINDER;
            ItemWriter<EmailTargetDto> writer = emailLogWriter.create(targetGroup);

            List<EmailTargetDto> items = List.of(
                    new EmailTargetDto(1L, "user1@example.com", "사용자1"),
                    new EmailTargetDto(2L, "user2@example.com", "사용자2")
            );
            Chunk<EmailTargetDto> chunk = new Chunk<>(items);

            // when
            writer.write(chunk);

            // then
            verify(sesEmailSender, times(2)).send(anyString(), anyString(), anyString(), eq("HTML"));
            verify(emailLogService, times(2)).save(any(EmailTargetDto.class), eq(targetGroup), anyString(), anyString(), eq(EmailLogStatus.SENT), isNull());
        }

        @Test
        @DisplayName("빈 chunk를 write하면 발송이 호출되지 않는다")
        void shouldNotSendWhenEmptyChunk() throws Exception {
            // given
            String targetGroup = TargetGroup.DORMANT_RETURN;
            ItemWriter<EmailTargetDto> writer = emailLogWriter.create(targetGroup);
            Chunk<EmailTargetDto> emptyChunk = new Chunk<>(List.of());

            // when
            writer.write(emptyChunk);

            // then
            verify(sesEmailSender, never()).send(anyString(), anyString(), anyString(), anyString());
            verify(emailLogService, never()).save(any(), anyString(), anyString(), anyString(), anyString(), any());
        }

        @Test
        @DisplayName("SES 발송 실패 시 FAILED로 저장하고 다음 대상으로 계속 진행한다")
        void shouldSaveFailedAndContinueOnSendError() throws Exception {
            // given
            String targetGroup = TargetGroup.VIP_THANKS;
            ItemWriter<EmailTargetDto> writer = emailLogWriter.create(targetGroup);

            List<EmailTargetDto> items = List.of(
                    new EmailTargetDto(1L, "fail@example.com", "실패유저"),
                    new EmailTargetDto(2L, "success@example.com", "성공유저")
            );
            Chunk<EmailTargetDto> chunk = new Chunk<>(items);

            doThrow(new RuntimeException("SES error"))
                    .doNothing()
                    .when(sesEmailSender).send(anyString(), anyString(), anyString(), eq("HTML"));

            // when & then - 예외가 throw되지 않음 (개별 실패는 전체 Job 중단 안 함)
            assertThatCode(() -> writer.write(chunk)).doesNotThrowAnyException();

            // 첫 번째: FAILED, 두 번째: SENT
            verify(emailLogService).save(eq(items.get(0)), eq(targetGroup), anyString(), anyString(), eq(EmailLogStatus.FAILED), anyString());
            verify(emailLogService).save(eq(items.get(1)), eq(targetGroup), anyString(), anyString(), eq(EmailLogStatus.SENT), isNull());
        }
    }
}
