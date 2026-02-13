package server.onetime.batch.config;

import static org.mockito.Mockito.*;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import server.onetime.batch.service.EmailContentProvider;
import server.onetime.batch.service.EmailLogService;
import server.onetime.batch.service.SesEmailSender;

/**
 * Job 통합 테스트용 공통 설정
 * SesEmailSender, EmailLogService, EmailContentProvider를 Mock으로 교체하여
 * 실제 AWS 호출을 차단한다.
 */
@TestConfiguration
public class BatchTestConfig {

    @Bean
    @Primary
    public SesEmailSender sesEmailSender() {
        return mock(SesEmailSender.class);
    }

    @Bean
    @Primary
    public EmailLogService emailLogService() {
        return mock(EmailLogService.class);
    }

    @Bean
    @Primary
    public EmailContentProvider emailContentProvider() {
        EmailContentProvider provider = new EmailContentProvider();
        return provider;
    }
}
