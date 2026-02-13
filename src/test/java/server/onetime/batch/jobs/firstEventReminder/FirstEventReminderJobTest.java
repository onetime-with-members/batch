package server.onetime.batch.jobs.firstEventReminder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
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
@DisplayName("FirstEventReminderJob 통합 테스트")
class FirstEventReminderJobTest extends DatabaseTestConfig {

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
        Step step = new StepBuilder("firstEventReminderStep_test", jobRepository)
                .<EmailTargetDto, EmailTargetDto>chunk(100, transactionManager)
                .reader(new ListItemReader<>(items))
                .writer(emailLogWriter.create(TargetGroup.FIRST_EVENT_REMINDER))
                .build();

        return new JobBuilder("firstEventReminderJob_test", jobRepository)
                .start(step)
                .build();
    }

    @Test
    @DisplayName("대상 유저가 있으면 Writer가 EmailSendService.send()를 호출한다")
    void shouldCallSendWhenTargetsExist() throws Exception {
        // given
        List<EmailTargetDto> targets = List.of(
                new EmailTargetDto(1L, "target@example.com", "대상유저"),
                new EmailTargetDto(2L, "target2@example.com", "대상유저2")
        );
        jobLauncherTestUtils.setJob(createTestJob(targets));

        // when
        JobExecution execution = jobLauncherTestUtils.launchJob(uniqueJobParameters());

        // then
        assertThat(execution.getStatus()).isEqualTo(BatchStatus.COMPLETED);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<EmailTargetDto>> captor = ArgumentCaptor.forClass(List.class);
        verify(emailSendService).send(captor.capture(), eq(TargetGroup.FIRST_EVENT_REMINDER));

        List<EmailTargetDto> sent = captor.getValue();
        assertThat(sent).hasSize(2);
        assertThat(sent.get(0).email()).isEqualTo("target@example.com");
        assertThat(sent.get(0).userId()).isEqualTo(1L);
        assertThat(sent.get(0).nickname()).isEqualTo("대상유저");
        assertThat(sent.get(1).email()).isEqualTo("target2@example.com");
    }

    @Test
    @DisplayName("대상 유저가 없으면 Job은 COMPLETED로 끝나고 send()가 호출되지 않는다")
    void shouldCompleteWithoutSendWhenNoTargets() throws Exception {
        // given
        jobLauncherTestUtils.setJob(createTestJob(List.of()));

        // when
        JobExecution execution = jobLauncherTestUtils.launchJob(uniqueJobParameters());

        // then
        assertThat(execution.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        verify(emailSendService, org.mockito.Mockito.never()).send(
                org.mockito.ArgumentMatchers.anyList(),
                eq(TargetGroup.FIRST_EVENT_REMINDER)
        );
    }

    @Test
    @DisplayName("100건 초과 시 청크 단위로 여러 번 send()가 호출된다")
    void shouldCallSendMultipleTimesForLargeChunks() throws Exception {
        // given - 150건 (chunk size 100 -> 2번 호출)
        List<EmailTargetDto> targets = java.util.stream.IntStream.rangeClosed(1, 150)
                .mapToObj(i -> new EmailTargetDto((long) i, "user" + i + "@example.com", "유저" + i))
                .toList();
        jobLauncherTestUtils.setJob(createTestJob(targets));

        // when
        JobExecution execution = jobLauncherTestUtils.launchJob(uniqueJobParameters());

        // then
        assertThat(execution.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        verify(emailSendService, org.mockito.Mockito.times(2)).send(
                org.mockito.ArgumentMatchers.anyList(),
                eq(TargetGroup.FIRST_EVENT_REMINDER)
        );
    }
}
