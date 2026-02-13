package server.onetime.batch.repository;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import server.onetime.batch.repository.entity.EmailLog;

public interface EmailLogRepository extends JpaRepository<EmailLog, Long> {

    /**
     * 이미 발송된 userId 목록 조회 (IN 쿼리로 N+1 방지)
     */
    @Query("SELECT el.userId FROM EmailLog el WHERE el.userId IN :userIds AND el.targetGroup = :targetGroup")
    Set<Long> findSentUserIds(@Param("userIds") List<Long> userIds, @Param("targetGroup") String targetGroup);

    /**
     * 비관적 락으로 EmailLog 조회 (SQS 동시 처리 시 경합 조건 방지)
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT el FROM EmailLog el WHERE el.id = :id")
    Optional<EmailLog> findByIdForUpdate(@Param("id") Long id);
}
