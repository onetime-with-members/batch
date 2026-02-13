package server.onetime.batch.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import software.amazon.awssdk.services.ses.SesClient;
import software.amazon.awssdk.services.ses.model.Body;
import software.amazon.awssdk.services.ses.model.Content;
import software.amazon.awssdk.services.ses.model.Destination;
import software.amazon.awssdk.services.ses.model.Message;
import software.amazon.awssdk.services.ses.model.SendEmailRequest;

@Component
@RequiredArgsConstructor
@Slf4j
public class SesEmailSender {

    private final SesClient sesClient;

    @Value("${aws.ses.from-email:no-reply@onetime-with-members.com}")
    private String fromEmail;

    @Value("${aws.ses.rate-limit-delay-ms:100}")
    private long rateLimitDelayMs;

    public void send(String to, String subject, String content, String contentType) {
        Body body;
        if ("HTML".equalsIgnoreCase(contentType)) {
            body = Body.builder()
                    .html(Content.builder().charset("UTF-8").data(content).build())
                    .build();
        } else {
            body = Body.builder()
                    .text(Content.builder().charset("UTF-8").data(content).build())
                    .build();
        }

        SendEmailRequest request = SendEmailRequest.builder()
                .source(fromEmail)
                .destination(Destination.builder().toAddresses(to).build())
                .message(Message.builder()
                        .subject(Content.builder().charset("UTF-8").data(subject).build())
                        .body(body)
                        .build())
                .build();

        sesClient.sendEmail(request);

        if (rateLimitDelayMs > 0) {
            try {
                Thread.sleep(rateLimitDelayMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
