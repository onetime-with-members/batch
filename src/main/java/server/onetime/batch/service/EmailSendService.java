package server.onetime.batch.service;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import lombok.extern.slf4j.Slf4j;
import server.onetime.batch.dto.EmailSendResult;
import server.onetime.batch.dto.EmailTargetDto;

/**
 * 백엔드 API를 호출하여 이메일 발송
 * POST /admin/email/send-by-template
 */
@Service
@Slf4j
public class EmailSendService {

    private final RestClient restClient;

    public EmailSendService(
            @Value("${backend.api.base-url}") String baseUrl,
            @Value("${backend.api.admin-key:}") String adminKey
    ) {
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader("X-Admin-Key", adminKey)
                .build();
    }

    /**
     * 백엔드 send-by-template API 호출
     *
     * @param targets     발송 대상 목록
     * @param targetGroup target_group (템플릿 코드로 사용)
     * @return 발송 결과
     */
    public EmailSendResult send(List<EmailTargetDto> targets, String targetGroup) {
        List<String> emails = targets.stream().map(EmailTargetDto::email).toList();
        List<Long> userIds = targets.stream().map(EmailTargetDto::userId).toList();

        SendByTemplateRequest request = new SendByTemplateRequest(targetGroup, emails, userIds);

        try {
            restClient.post()
                    .uri("/admin/email/send-by-template")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .toBodilessEntity();

            log.info("[{}] 이메일 발송 요청 성공 - {}건", targetGroup, targets.size());
            return new EmailSendResult(targetGroup, targets.size(), true, null);
        } catch (Exception e) {
            log.error("[{}] 이메일 발송 요청 실패: {}", targetGroup, e.getMessage());
            return new EmailSendResult(targetGroup, targets.size(), false, e.getMessage());
        }
    }

    private record SendByTemplateRequest(
            String templateCode,
            List<String> to,
            List<Long> userIds
    ) {}
}
