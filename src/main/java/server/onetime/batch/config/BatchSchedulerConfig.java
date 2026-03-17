package server.onetime.batch.config;

import java.time.Instant;

import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.core.JobParametersInvalidException;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.batch.core.repository.JobExecutionAlreadyRunningException;
import org.springframework.batch.core.repository.JobInstanceAlreadyCompleteException;
import org.springframework.batch.core.repository.JobRestartException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name = "app.scheduler.enabled", havingValue = "true", matchIfMissing = true)
public class BatchSchedulerConfig {

    private final JobLauncher jobLauncher;
    private final Job firstEventReminderJob;
    private final Job dormantReturnJob;
    private final Job vipThanksJob;
    private final Job eventCompletionJob;
    private final Job participantToHostJob;
    private final Job firstConfirmCongratsJob;

    @Scheduled(cron = "${batch.schedule.email-jobs}")
    public void runAllEmailJobs() {
        runJob("firstEventReminderJob", firstEventReminderJob);
        runJob("dormantReturnJob", dormantReturnJob);
        runJob("vipThanksJob", vipThanksJob);
        runJob("eventCompletionJob", eventCompletionJob);
        runJob("participantToHostJob", participantToHostJob);
        runJob("firstConfirmCongratsJob", firstConfirmCongratsJob);
    }

    private void runJob(String jobName, Job job) {
        JobParameters params = new JobParametersBuilder()
                .addLong("timestamp", Instant.now().toEpochMilli())
                .toJobParameters();
        try {
            JobExecution execution = jobLauncher.run(job, params);
            if (execution.getStatus() == BatchStatus.COMPLETED) {
                log.info("[{}] 배치 실행 완료", jobName);
            } else {
                log.warn("[{}] 배치 실행 종료 - 상태: {}", jobName, execution.getStatus());
            }
        } catch (JobExecutionAlreadyRunningException e) {
            log.warn("[{}] 배치가 이미 실행 중입니다", jobName);
        } catch (JobInstanceAlreadyCompleteException e) {
            log.debug("[{}] 동일 파라미터로 이미 실행 완료된 배치입니다", jobName);
        } catch (JobParametersInvalidException e) {
            log.error("[{}] 잘못된 Job 파라미터: {}", jobName, e.getMessage());
        } catch (JobRestartException e) {
            log.error("[{}] Job 재시작 실패: {}", jobName, e.getMessage());
        } catch (Exception e) {
            log.error("[{}] 배치 실행 중 오류 발생", jobName, e);
        }
    }
}
