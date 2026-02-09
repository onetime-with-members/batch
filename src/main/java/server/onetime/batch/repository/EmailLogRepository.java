package server.onetime.batch.repository;

import java.util.List;
import java.util.Set;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import server.onetime.batch.repository.entity.EmailLog;

public interface EmailLogRepository extends JpaRepository<EmailLog, Long> {

    /**
     * 이미 발송된 userId 목록 조회 (IN 쿼리로 N+1 방지)
     */
    @Query("SELECT el.userId FROM EmailLog el WHERE el.userId IN :userIds AND el.targetGroup = :targetGroup")
    Set<Long> findSentUserIds(@Param("userIds") List<Long> userIds, @Param("targetGroup") String targetGroup);
}
