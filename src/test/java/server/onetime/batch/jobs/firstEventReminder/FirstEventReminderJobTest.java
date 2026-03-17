package server.onetime.batch.jobs.firstEventReminder;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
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
import server.onetime.batch.service.SesEmailSender;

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
    private SesEmailSender sesEmailSender;

    @BeforeEach
    void setUp() {
        reset(sesEmailSender);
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
    @DisplayName("대상 유저가 있으면 SES로 이메일을 발송한다")
    void shouldSendEmailWhenTargetsExist() throws Exception {
        List<EmailTargetDto> targets = List.of(
                new EmailTargetDto(1L, "target@example.com", "대상유저"),
                new EmailTargetDto(2L, "target2@example.com", "대상유저2")
        );
        jobLauncherTestUtils.setJob(createTestJob(targets));

        JobExecution execution = jobLauncherTestUtils.launchJob(uniqueJobParameters());

        assertThat(execution.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        verify(sesEmailSender, atLeastOnce()).send(anyString(), anyString(), anyString(), eq("HTML"));
    }

    @Test
    @DisplayName("대상 유저가 없으면 Job은 COMPLETED로 끝나고 발송이 호출되지 않는다")
    void shouldCompleteWithoutSendWhenNoTargets() throws Exception {
        jobLauncherTestUtils.setJob(createTestJob(List.of()));

        JobExecution execution = jobLauncherTestUtils.launchJob(uniqueJobParameters());

        assertThat(execution.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        verify(sesEmailSender, never()).send(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("100건 초과 시 청크 단위로 처리되며 Job은 COMPLETED로 끝난다")
    void shouldCompleteForLargeChunks() throws Exception {
        List<EmailTargetDto> targets = java.util.stream.IntStream.rangeClosed(1, 150)
                .mapToObj(i -> new EmailTargetDto((long) i, "user" + i + "@example.com", "유저" + i))
                .toList();
        jobLauncherTestUtils.setJob(createTestJob(targets));

        JobExecution execution = jobLauncherTestUtils.launchJob(uniqueJobParameters());

        assertThat(execution.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        verify(sesEmailSender, atLeastOnce()).send(anyString(), anyString(), anyString(), eq("HTML"));
    }
}
