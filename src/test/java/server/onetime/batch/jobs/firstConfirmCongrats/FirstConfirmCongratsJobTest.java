package server.onetime.batch.jobs.firstConfirmCongrats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.core.Step;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.item.support.ListItemReader;
import org.springframework.batch.test.JobLauncherTestUtils;
import org.springframework.batch.test.context.SpringBatchTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;

import server.onetime.batch.config.BatchTestConfig;
import server.onetime.batch.config.DatabaseTestConfig;
import server.onetime.batch.constant.TargetGroup;
import server.onetime.batch.dto.EmailTargetDto;
import server.onetime.batch.jobs.common.EmailLogWriter;
import server.onetime.batch.service.EmailSendService;

@SpringBatchTest
@SpringBootTest
@ActiveProfiles("test")
@Import(BatchTestConfig.class)
@DisplayName("FirstConfirmCongratsJob 통합 테스트")
class FirstConfirmCongratsJobTest extends DatabaseTestConfig {

    @Autowired
    private JobLauncherTestUtils jobLauncherTestUtils;

    @Autowired
    private JobRepository jobRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EmailLogWriter emailLogWriter;

    @Autowired
    private EmailSendService emailSendService;

    @BeforeEach
    void setUp() {
        reset(emailSendService);
        when(emailSendService.send(any(), anyString()))
                .thenAnswer(invocation -> {
                    String tg = invocation.getArgument(1);
                    @SuppressWarnings("unchecked")
                    java.util.List<?> t = invocation.getArgument(0);
                    return new server.onetime.batch.dto.EmailSendResult(tg, t.size(), true, null);
                });
    }

    private JobParameters uniqueJobParameters() {
        return new JobParametersBuilder()
                .addLong("timestamp", System.currentTimeMillis())
                .toJobParameters();
    }

    private Job createTestJob(List<EmailTargetDto> items) {
        Step step = new StepBuilder("firstConfirmCongratsStep_test", jobRepository)
                .<EmailTargetDto, EmailTargetDto>chunk(100, transactionManager)
                .reader(new ListItemReader<>(items))
                .writer(emailLogWriter.create(TargetGroup.FIRST_CONFIRM_CONGRATS))
                .build();

        return new JobBuilder("firstConfirmCongratsJob_test", jobRepository)
                .start(step)
                .build();
    }

    @Test
    @DisplayName("확정 축하 대상으로 first_confirm_congrats 그룹으로 send()가 호출된다")
    void shouldCallSendWithFirstConfirmCongratsGroup() throws Exception {
        // given
        List<EmailTargetDto> targets = List.of(
                new EmailTargetDto(1L, "congrats@example.com", "축하유저")
        );
        jobLauncherTestUtils.setJob(createTestJob(targets));

        // when
        JobExecution execution = jobLauncherTestUtils.launchJob(uniqueJobParameters());

        // then
        assertThat(execution.getStatus()).isEqualTo(BatchStatus.COMPLETED);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<EmailTargetDto>> captor = ArgumentCaptor.forClass(List.class);
        verify(emailSendService).send(captor.capture(), eq(TargetGroup.FIRST_CONFIRM_CONGRATS));
        assertThat(captor.getValue()).hasSize(1);
        assertThat(captor.getValue().get(0).email()).isEqualTo("congrats@example.com");
    }

    @Test
    @DisplayName("대상자가 없으면 send()가 호출되지 않는다")
    void shouldNotCallSendWhenNoTargets() throws Exception {
        // given
        jobLauncherTestUtils.setJob(createTestJob(List.of()));

        // when
        JobExecution execution = jobLauncherTestUtils.launchJob(uniqueJobParameters());

        // then
        assertThat(execution.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        verify(emailSendService, never()).send(
                org.mockito.ArgumentMatchers.anyList(),
                eq(TargetGroup.FIRST_CONFIRM_CONGRATS)
        );
    }

    @Test
    @DisplayName("DTO 필드가 Writer를 통해 정확히 전달된다")
    void shouldPassCorrectDtoFields() throws Exception {
        // given
        List<EmailTargetDto> targets = List.of(
                new EmailTargetDto(99L, "exact@example.com", "정확유저")
        );
        jobLauncherTestUtils.setJob(createTestJob(targets));

        // when
        JobExecution execution = jobLauncherTestUtils.launchJob(uniqueJobParameters());

        // then
        assertThat(execution.getStatus()).isEqualTo(BatchStatus.COMPLETED);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<EmailTargetDto>> captor = ArgumentCaptor.forClass(List.class);
        verify(emailSendService).send(captor.capture(), eq(TargetGroup.FIRST_CONFIRM_CONGRATS));

        EmailTargetDto sent = captor.getValue().get(0);
        assertThat(sent.userId()).isEqualTo(99L);
        assertThat(sent.email()).isEqualTo("exact@example.com");
        assertThat(sent.nickname()).isEqualTo("정확유저");
    }
}
