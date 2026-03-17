package server.onetime.batch.repository.entity;

import java.time.LocalDateTime;
import java.time.ZoneId;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "email_logs")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EmailLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "recipient", nullable = false)
    private String recipient;

    @Column(name = "subject", nullable = false, length = 500)
    private String subject;

    @Column(name = "content_type", length = 10)
    private String contentType;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "target_group", length = 50)
    private String targetGroup;

    @Column(name = "sent_at", nullable = false)
    private LocalDateTime sentAt;

    @Column(name = "content", columnDefinition = "TEXT")
    private String content;

    @Builder
    public EmailLog(Long userId, String recipient, String subject, String content,
                    String contentType, String status, String errorMessage, String targetGroup) {
        this.userId = userId;
        this.recipient = recipient;
        this.subject = subject;
        this.content = content;
        this.contentType = contentType;
        this.status = status;
        this.errorMessage = errorMessage;
        this.targetGroup = targetGroup;
        this.sentAt = LocalDateTime.now(ZoneId.of("Asia/Seoul"));
    }

    public void updateStatus(String status, String errorMessage) {
        this.status = status;
        this.errorMessage = errorMessage;
    }
}
