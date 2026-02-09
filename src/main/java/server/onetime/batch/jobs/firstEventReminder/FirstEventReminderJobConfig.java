package server.onetime.batch.jobs.firstEventReminder;

import java.util.Map;

import javax.sql.DataSource;

import org.springframework.batch.core.Job;
import org.springframework.batch.core.Step;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.item.database.JdbcPagingItemReader;
import org.springframework.batch.item.database.Order;
import org.springframework.batch.item.database.builder.JdbcPagingItemReaderBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

import lombok.RequiredArgsConstructor;
import server.onetime.batch.constant.TargetGroup;
import server.onetime.batch.dto.EmailTargetDto;
import server.onetime.batch.jobs.common.EmailLogWriter;

@Configuration
@RequiredArgsConstructor
public class FirstEventReminderJobConfig {

    private final JobRepository jobRepository;
    private final PlatformTransactionManager transactionManager;
    private final DataSource dataSource;
    private final EmailLogWriter emailLogWriter;

    @Bean
    public Job firstEventReminderJob() {
        return new JobBuilder("firstEventReminderJob", jobRepository)
                .start(firstEventReminderStep())
                .build();
    }

    @Bean
    public Step firstEventReminderStep() {
        return new StepBuilder("firstEventReminderStep", jobRepository)
                .<EmailTargetDto, EmailTargetDto>chunk(100, transactionManager)
                .reader(firstEventReminderReader())
                .writer(emailLogWriter.create(TargetGroup.FIRST_EVENT_REMINDER))
                .build();
    }

    @Bean
    public JdbcPagingItemReader<EmailTargetDto> firstEventReminderReader() {
        return new JdbcPagingItemReaderBuilder<EmailTargetDto>()
                .name("firstEventReminderReader")
                .dataSource(dataSource)
                .selectClause("SELECT u.users_id, u.email, u.nickname")
                .fromClause("FROM users u")
                .whereClause("""
                        WHERE u.status = 'ACTIVE'
                          AND u.created_date < DATE_SUB(NOW(), INTERVAL 2 DAY)
                          AND NOT EXISTS (
                              SELECT 1 FROM event_participations ep
                              WHERE ep.users_id = u.users_id
                                AND ep.event_status IN ('CREATOR', 'CREATOR_AND_PARTICIPANT')
                          )
                          AND NOT EXISTS (
                              SELECT 1 FROM email_logs el
                              WHERE el.user_id = u.users_id AND el.target_group = 'first_event_reminder'
                          )
                        """)
                .sortKeys(Map.of("u.users_id", Order.ASCENDING))
                .pageSize(100)
                .rowMapper((rs, rowNum) -> new EmailTargetDto(
                        rs.getLong("users_id"),
                        rs.getString("email"),
                        rs.getString("nickname")
                ))
                .build();
    }
}
