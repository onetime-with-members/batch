package server.onetime.batch.jobs.firstConfirmCongrats;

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
public class FirstConfirmCongratsJobConfig {

    private final JobRepository jobRepository;
    private final PlatformTransactionManager transactionManager;
    private final DataSource dataSource;
    private final EmailLogWriter emailLogWriter;

    @Bean
    public Job firstConfirmCongratsJob() {
        return new JobBuilder("firstConfirmCongratsJob", jobRepository)
                .start(firstConfirmCongratsStep())
                .build();
    }

    @Bean
    public Step firstConfirmCongratsStep() {
        return new StepBuilder("firstConfirmCongratsStep", jobRepository)
                .<EmailTargetDto, EmailTargetDto>chunk(100, transactionManager)
                .reader(firstConfirmCongratsReader())
                .writer(emailLogWriter.create(TargetGroup.FIRST_CONFIRM_CONGRATS))
                .build();
    }

    @Bean
    public JdbcPagingItemReader<EmailTargetDto> firstConfirmCongratsReader() {
        return new JdbcPagingItemReaderBuilder<EmailTargetDto>()
                .name("firstConfirmCongratsReader")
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
                                AND e.status = 'CONFIRMED'
                                AND e.confirmed_at BETWEEN DATE_SUB(NOW(), INTERVAL 2 DAY) AND DATE_SUB(NOW(), INTERVAL 1 DAY)
                          )
                          AND NOT EXISTS (
                              SELECT 1 FROM email_logs el
                              WHERE el.user_id = u.users_id AND el.target_group = 'first_confirm_congrats'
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
