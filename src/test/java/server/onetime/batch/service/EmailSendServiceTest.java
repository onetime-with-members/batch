package server.onetime.batch.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.match.MockRestRequestMatchers;
import org.springframework.test.web.client.response.MockRestResponseCreators;
import org.springframework.web.client.RestClient;

import server.onetime.batch.constant.TargetGroup;
import server.onetime.batch.dto.EmailSendResult;
import server.onetime.batch.dto.EmailTargetDto;

@DisplayName("EmailSendService 단위 테스트")
class EmailSendServiceTest {

    private EmailSendService emailSendService;
    private MockRestServiceServer mockServer;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder()
                .baseUrl("http://localhost:8080")
                .defaultHeader("X-Admin-Key", "test-key");

        mockServer = MockRestServiceServer.bindTo(builder).build();

        RestClient restClient = builder.build();
        emailSendService = new EmailSendService("http://localhost:8080", "test-key");
        ReflectionTestUtils.setField(emailSendService, "restClient", restClient);
    }

    @Nested
    @DisplayName("send() 메서드")
    class SendMethod {

        @Test
        @DisplayName("성공 - 대상자 목록을 전달하면 성공 결과를 반환한다")
        void send_success() {
            // given
            List<EmailTargetDto> targets = List.of(
                    new EmailTargetDto(1L, "user1@example.com", "사용자1"),
                    new EmailTargetDto(2L, "user2@example.com", "사용자2")
            );

            mockServer.expect(MockRestRequestMatchers.requestTo("http://localhost:8080/admin/email/send-by-template"))
                    .andExpect(MockRestRequestMatchers.method(HttpMethod.POST))
                    .andExpect(MockRestRequestMatchers.content().contentType(MediaType.APPLICATION_JSON))
                    .andRespond(MockRestResponseCreators.withSuccess());

            // when
            EmailSendResult result = emailSendService.send(targets, TargetGroup.FIRST_EVENT_REMINDER);

            // then
            assertThat(result.success()).isTrue();
            assertThat(result.count()).isEqualTo(2);
            assertThat(result.targetGroup()).isEqualTo(TargetGroup.FIRST_EVENT_REMINDER);
            assertThat(result.errorMessage()).isNull();

            mockServer.verify();
        }

        @Test
        @DisplayName("실패 - API 서버 에러 시 실패 결과를 반환한다")
        void send_serverError() {
            // given
            List<EmailTargetDto> targets = List.of(
                    new EmailTargetDto(1L, "user1@example.com", "사용자1")
            );

            mockServer.expect(MockRestRequestMatchers.requestTo("http://localhost:8080/admin/email/send-by-template"))
                    .andExpect(MockRestRequestMatchers.method(HttpMethod.POST))
                    .andRespond(MockRestResponseCreators.withServerError());

            // when
            EmailSendResult result = emailSendService.send(targets, TargetGroup.DORMANT_RETURN);

            // then
            assertThat(result.success()).isFalse();
            assertThat(result.count()).isEqualTo(1);
            assertThat(result.targetGroup()).isEqualTo(TargetGroup.DORMANT_RETURN);
            assertThat(result.errorMessage()).isNotNull();
        }

        @Test
        @DisplayName("빈 리스트 - 대상자가 없어도 API를 호출하고 count 0 성공 결과를 반환한다")
        void send_emptyList() {
            // given
            List<EmailTargetDto> targets = Collections.emptyList();

            mockServer.expect(MockRestRequestMatchers.requestTo("http://localhost:8080/admin/email/send-by-template"))
                    .andExpect(MockRestRequestMatchers.method(HttpMethod.POST))
                    .andRespond(MockRestResponseCreators.withSuccess());

            // when
            EmailSendResult result = emailSendService.send(targets, TargetGroup.VIP_THANKS);

            // then
            assertThat(result.success()).isTrue();
            assertThat(result.count()).isZero();
            assertThat(result.targetGroup()).isEqualTo(TargetGroup.VIP_THANKS);

            mockServer.verify();
        }

        @Test
        @DisplayName("성공 - 요청 본문에 올바른 templateCode, to, userIds가 포함된다")
        void send_correctRequestBody() {
            // given
            List<EmailTargetDto> targets = List.of(
                    new EmailTargetDto(10L, "test@example.com", "테스트유저")
            );

            mockServer.expect(MockRestRequestMatchers.requestTo("http://localhost:8080/admin/email/send-by-template"))
                    .andExpect(MockRestRequestMatchers.method(HttpMethod.POST))
                    .andExpect(MockRestRequestMatchers.content().contentType(MediaType.APPLICATION_JSON))
                    .andExpect(MockRestRequestMatchers.jsonPath("$.templateCode").value(TargetGroup.EVENT_COMPLETION))
                    .andExpect(MockRestRequestMatchers.jsonPath("$.to[0]").value("test@example.com"))
                    .andExpect(MockRestRequestMatchers.jsonPath("$.userIds[0]").value(10))
                    .andRespond(MockRestResponseCreators.withSuccess());

            // when
            EmailSendResult result = emailSendService.send(targets, TargetGroup.EVENT_COMPLETION);

            // then
            assertThat(result.success()).isTrue();
            mockServer.verify();
        }

        @Test
        @DisplayName("성공 - 여러 대상자의 email과 userId가 올바르게 매핑된다")
        void send_multipleTargets_correctMapping() {
            // given
            List<EmailTargetDto> targets = List.of(
                    new EmailTargetDto(1L, "a@example.com", "유저A"),
                    new EmailTargetDto(2L, "b@example.com", "유저B"),
                    new EmailTargetDto(3L, "c@example.com", "유저C")
            );

            mockServer.expect(MockRestRequestMatchers.requestTo("http://localhost:8080/admin/email/send-by-template"))
                    .andExpect(MockRestRequestMatchers.method(HttpMethod.POST))
                    .andExpect(MockRestRequestMatchers.jsonPath("$.to.length()").value(3))
                    .andExpect(MockRestRequestMatchers.jsonPath("$.userIds.length()").value(3))
                    .andExpect(MockRestRequestMatchers.jsonPath("$.to[0]").value("a@example.com"))
                    .andExpect(MockRestRequestMatchers.jsonPath("$.to[1]").value("b@example.com"))
                    .andExpect(MockRestRequestMatchers.jsonPath("$.to[2]").value("c@example.com"))
                    .andExpect(MockRestRequestMatchers.jsonPath("$.userIds[0]").value(1))
                    .andExpect(MockRestRequestMatchers.jsonPath("$.userIds[1]").value(2))
                    .andExpect(MockRestRequestMatchers.jsonPath("$.userIds[2]").value(3))
                    .andRespond(MockRestResponseCreators.withSuccess());

            // when
            EmailSendResult result = emailSendService.send(targets, TargetGroup.PARTICIPANT_TO_HOST);

            // then
            assertThat(result.success()).isTrue();
            assertThat(result.count()).isEqualTo(3);
            mockServer.verify();
        }

        @Test
        @DisplayName("실패 - 404 응답 시 실패 결과를 반환한다")
        void send_notFound() {
            // given
            List<EmailTargetDto> targets = List.of(
                    new EmailTargetDto(1L, "user@example.com", "유저")
            );

            mockServer.expect(MockRestRequestMatchers.requestTo("http://localhost:8080/admin/email/send-by-template"))
                    .andExpect(MockRestRequestMatchers.method(HttpMethod.POST))
                    .andRespond(MockRestResponseCreators.withStatus(HttpStatus.NOT_FOUND));

            // when
            EmailSendResult result = emailSendService.send(targets, TargetGroup.FIRST_CONFIRM_CONGRATS);

            // then
            assertThat(result.success()).isFalse();
            assertThat(result.targetGroup()).isEqualTo(TargetGroup.FIRST_CONFIRM_CONGRATS);
            assertThat(result.errorMessage()).isNotNull();
        }
    }
}
