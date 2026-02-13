package server.onetime.batch.config;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import server.onetime.batch.dto.EmailSendResult;
import server.onetime.batch.service.EmailSendService;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Job 통합 테스트용 공통 설정
 * EmailSendService를 Mock으로 교체하여 실제 API 호출을 차단한다.
 */
@TestConfiguration
public class BatchTestConfig {

    @Bean
    @Primary
    public EmailSendService emailSendService() {
        EmailSendService mock = mock(EmailSendService.class);
        when(mock.send(any(), anyString()))
                .thenAnswer(invocation -> {
                    String targetGroup = invocation.getArgument(1);
                    @SuppressWarnings("unchecked")
                    java.util.List<?> targets = invocation.getArgument(0);
                    return new EmailSendResult(targetGroup, targets.size(), true, null);
                });
        return mock;
    }
}
