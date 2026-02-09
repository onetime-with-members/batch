package side.onetime.batch.jobs.dormantReturn;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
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

import side.onetime.batch.config.BatchTestConfig;
import side.onetime.batch.config.DatabaseTestConfig;
import side.onetime.batch.constant.TargetGroup;
import side.onetime.batch.dto.EmailTargetDto;
import side.onetime.batch.jobs.common.EmailLogWriter;
import side.onetime.batch.service.EmailSendService;

@SpringBatchTest
@SpringBootTest
@ActiveProfiles("test")
@Import(BatchTestConfig.class)
@DisplayName("DormantReturnJob 통합 테스트")
class DormantReturnJobTest extends DatabaseTestConfig {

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
                    return new side.onetime.batch.dto.EmailSendResult(tg, t.size(), true, null);
                });
    }

    private JobParameters uniqueJobParameters() {
        return new JobParametersBuilder()
                .addLong("timestamp", System.currentTimeMillis())
                .toJobParameters();
    }

    private Job createTestJob(List<EmailTargetDto> items) {
        Step step = new StepBuilder("dormantReturnStep_test", jobRepository)
                .<EmailTargetDto, EmailTargetDto>chunk(100, transactionManager)
                .reader(new ListItemReader<>(items))
                .writer(emailLogWriter.create(TargetGroup.DORMANT_RETURN))
                .build();

        return new JobBuilder("dormantReturnJob_test", jobRepository)
                .start(step)
                .build();
    }

    @Test
    @DisplayName("휴면 유저 대상으로 dormant_return 그룹으로 send()가 호출된다")
    void shouldCallSendWithDormantReturnGroup() throws Exception {
        // given
        List<EmailTargetDto> targets = List.of(
                new EmailTargetDto(10L, "dormant@example.com", "휴면유저")
        );
        jobLauncherTestUtils.setJob(createTestJob(targets));

        // when
        JobExecution execution = jobLauncherTestUtils.launchJob(uniqueJobParameters());

        // then
        assertThat(execution.getStatus()).isEqualTo(BatchStatus.COMPLETED);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<EmailTargetDto>> captor = ArgumentCaptor.forClass(List.class);
        verify(emailSendService).send(captor.capture(), eq(TargetGroup.DORMANT_RETURN));

        assertThat(captor.getValue()).hasSize(1);
        assertThat(captor.getValue().get(0).userId()).isEqualTo(10L);
        assertThat(captor.getValue().get(0).email()).isEqualTo("dormant@example.com");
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
                eq(TargetGroup.DORMANT_RETURN)
        );
    }

    @Test
    @DisplayName("다수의 휴면 유저 데이터가 정상적으로 Writer를 통해 전달된다")
    void shouldSendMultipleDormantUsers() throws Exception {
        // given
        List<EmailTargetDto> targets = List.of(
                new EmailTargetDto(1L, "user1@example.com", "유저1"),
                new EmailTargetDto(2L, "user2@example.com", "유저2"),
                new EmailTargetDto(3L, "user3@example.com", "유저3")
        );
        jobLauncherTestUtils.setJob(createTestJob(targets));

        // when
        JobExecution execution = jobLauncherTestUtils.launchJob(uniqueJobParameters());

        // then
        assertThat(execution.getStatus()).isEqualTo(BatchStatus.COMPLETED);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<EmailTargetDto>> captor = ArgumentCaptor.forClass(List.class);
        verify(emailSendService).send(captor.capture(), eq(TargetGroup.DORMANT_RETURN));
        assertThat(captor.getValue()).hasSize(3);
    }
}
