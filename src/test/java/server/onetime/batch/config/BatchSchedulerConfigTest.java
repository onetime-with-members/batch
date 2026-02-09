package server.onetime.batch.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
@Import(BatchTestConfig.class)
@DisplayName("BatchSchedulerConfig 테스트")
class BatchSchedulerConfigTest extends DatabaseTestConfig {

    @Autowired
    private ApplicationContext applicationContext;

    @Test
    @DisplayName("app.scheduler.enabled=false이면 BatchSchedulerConfig 빈이 생성되지 않는다")
    void shouldNotCreateSchedulerWhenDisabled() {
        // application-test.yml에서 app.scheduler.enabled=false 설정
        assertThat(applicationContext.getBeansOfType(BatchSchedulerConfig.class)).isEmpty();
    }

    @Test
    @DisplayName("6개 Job 빈이 모두 등록되어 있다")
    void shouldRegisterAllJobBeans() {
        assertThat(applicationContext.containsBean("firstEventReminderJob")).isTrue();
        assertThat(applicationContext.containsBean("dormantReturnJob")).isTrue();
        assertThat(applicationContext.containsBean("vipThanksJob")).isTrue();
        assertThat(applicationContext.containsBean("eventCompletionJob")).isTrue();
        assertThat(applicationContext.containsBean("participantToHostJob")).isTrue();
        assertThat(applicationContext.containsBean("firstConfirmCongratsJob")).isTrue();
    }

    @Test
    @DisplayName("6개 Step 빈이 모두 등록되어 있다")
    void shouldRegisterAllStepBeans() {
        assertThat(applicationContext.containsBean("firstEventReminderStep")).isTrue();
        assertThat(applicationContext.containsBean("dormantReturnStep")).isTrue();
        assertThat(applicationContext.containsBean("vipThanksStep")).isTrue();
        assertThat(applicationContext.containsBean("eventCompletionStep")).isTrue();
        assertThat(applicationContext.containsBean("participantToHostStep")).isTrue();
        assertThat(applicationContext.containsBean("firstConfirmCongratsStep")).isTrue();
    }
}
