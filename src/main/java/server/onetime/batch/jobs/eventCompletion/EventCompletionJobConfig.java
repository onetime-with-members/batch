package server.onetime.batch.jobs.eventCompletion;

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
public class EventCompletionJobConfig {

    private final JobRepository jobRepository;
    private final PlatformTransactionManager transactionManager;
    private final DataSource dataSource;
    private final EmailLogWriter emailLogWriter;

    @Bean
    public Job eventCompletionJob() {
        return new JobBuilder("eventCompletionJob", jobRepository)
                .start(eventCompletionStep())
                .build();
    }

    @Bean
    public Step eventCompletionStep() {
        return new StepBuilder("eventCompletionStep", jobRepository)
                .<EmailTargetDto, EmailTargetDto>chunk(100, transactionManager)
                .reader(eventCompletionReader())
                .writer(emailLogWriter.create(TargetGroup.EVENT_COMPLETION))
                .build();
    }

    @Bean
    public JdbcPagingItemReader<EmailTargetDto> eventCompletionReader() {
        return new JdbcPagingItemReaderBuilder<EmailTargetDto>()
                .name("eventCompletionReader")
                .dataSource(dataSource)
                .selectClause("SELECT u.users_id, u.email, u.nickname")
                .fromClause("FROM users u")
                .whereClause("""
                        WHERE u.status = 'ACTIVE'
                          AND EXISTS (
                              SELECT 1 FROM event_participations ep
                              JOIN events e ON e.events_id = ep.events_id
                              WHERE ep.users_id = u.users_id
                                AND ep.event_status IN ('CREATOR', 'CREATOR_AND_PARTICIPANT')
                                AND e.status = 'ACTIVE'
                                AND e.created_date < DATE_SUB(NOW(), INTERVAL 7 DAY)
                          )
                          AND NOT EXISTS (
                              SELECT 1 FROM email_logs el
                              WHERE el.user_id = u.users_id AND el.target_group = 'event_completion'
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
