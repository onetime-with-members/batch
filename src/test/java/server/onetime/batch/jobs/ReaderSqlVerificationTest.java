package server.onetime.batch.jobs;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.LocalDateTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import server.onetime.batch.config.BatchTestConfig;
import server.onetime.batch.config.DatabaseTestConfig;

/**
 * Reader SQL 쿼리 검증 테스트
 *
 * Testcontainers MySQL에서 프로덕션과 동일한 SQL로 각 Job Reader의 쿼리 로직을 검증한다.
 */
@SpringBootTest
@ActiveProfiles("test")
@Import(BatchTestConfig.class)
@DisplayName("Reader SQL 쿼리 로직 검증 (MySQL)")
class ReaderSqlVerificationTest extends DatabaseTestConfig {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void cleanUp() {
        jdbcTemplate.execute("DELETE FROM email_logs");
        jdbcTemplate.execute("DELETE FROM event_participations");
        jdbcTemplate.execute("DELETE FROM refresh_token");
        jdbcTemplate.execute("DELETE FROM events");
        jdbcTemplate.execute("DELETE FROM users");
    }

    @Nested
    @DisplayName("FirstEventReminder SQL 검증")
    class FirstEventReminderSql {

        private static final String QUERY = """
                SELECT u.users_id, u.email, u.nickname
                FROM users u
                WHERE u.status = 'ACTIVE'
                  AND u.created_date < DATE_SUB(NOW(), INTERVAL 2 DAY)
                  AND NOT EXISTS (
                      SELECT 1 FROM event_participations ep
                      WHERE ep.users_id = u.users_id
                        AND ep.event_status IN ('CREATOR', 'CREATOR_AND_PARTICIPANT')
                  )
                  AND NOT EXISTS (
                      SELECT 1 FROM email_logs el
                      WHERE el.user_id = u.users_id AND el.target_group = 'first_event_reminder'
                  )
                ORDER BY u.users_id
                """;

        @Test
        @DisplayName("가입 3일 전, 이벤트 없는 ACTIVE 유저가 조회된다")
        void shouldSelectEligibleUser() {
            jdbcTemplate.update(
                    "INSERT INTO users (users_id, email, nickname, status, created_date) VALUES (?, ?, ?, ?, ?)",
                    1L, "target@example.com", "대상유저", "ACTIVE",
                    Timestamp.valueOf(LocalDateTime.now().minusDays(3))
            );

            var results = jdbcTemplate.queryForList(QUERY);
            assertThat(results).hasSize(1);
            assertThat(results.get(0).get("email")).isEqualTo("target@example.com");
        }

        @Test
        @DisplayName("가입 2일 미만인 유저는 조회되지 않는다 (경계값)")
        void shouldNotSelectBoundaryUser() {
            jdbcTemplate.update(
                    "INSERT INTO users (users_id, email, nickname, status, created_date) VALUES (?, ?, ?, ?, ?)",
                    1L, "boundary@example.com", "경계유저", "ACTIVE",
                    Timestamp.valueOf(LocalDateTime.now().minusDays(2).plusHours(1))
            );

            var results = jdbcTemplate.queryForList(QUERY);
            assertThat(results).isEmpty();
        }

        @Test
        @DisplayName("CREATOR인 유저는 제외된다")
        void shouldExcludeCreator() {
            jdbcTemplate.update(
                    "INSERT INTO users (users_id, email, nickname, status, created_date) VALUES (?, ?, ?, ?, ?)",
                    1L, "creator@example.com", "생성자", "ACTIVE",
                    Timestamp.valueOf(LocalDateTime.now().minusDays(5))
            );
            jdbcTemplate.update(
                    "INSERT INTO events (events_id, title, status) VALUES (?, ?, ?)",
                    1L, "이벤트", "ACTIVE"
            );
            jdbcTemplate.update(
                    "INSERT INTO event_participations (users_id, events_id, event_status) VALUES (?, ?, ?)",
                    1L, 1L, "CREATOR"
            );

            var results = jdbcTemplate.queryForList(QUERY);
            assertThat(results).isEmpty();
        }

        @Test
        @DisplayName("CREATOR_AND_PARTICIPANT인 유저도 제외된다")
        void shouldExcludeCreatorAndParticipant() {
            jdbcTemplate.update(
                    "INSERT INTO users (users_id, email, nickname, status, created_date) VALUES (?, ?, ?, ?, ?)",
                    1L, "both@example.com", "복합", "ACTIVE",
                    Timestamp.valueOf(LocalDateTime.now().minusDays(5))
            );
            jdbcTemplate.update(
                    "INSERT INTO events (events_id, title, status) VALUES (?, ?, ?)",
                    1L, "이벤트", "ACTIVE"
            );
            jdbcTemplate.update(
                    "INSERT INTO event_participations (users_id, events_id, event_status) VALUES (?, ?, ?)",
                    1L, 1L, "CREATOR_AND_PARTICIPANT"
            );

            var results = jdbcTemplate.queryForList(QUERY);
            assertThat(results).isEmpty();
        }

        @Test
        @DisplayName("PARTICIPANT로만 참여한 유저는 제외되지 않는다")
        void shouldNotExcludeParticipantOnly() {
            jdbcTemplate.update(
                    "INSERT INTO users (users_id, email, nickname, status, created_date) VALUES (?, ?, ?, ?, ?)",
                    1L, "participant@example.com", "참여자", "ACTIVE",
                    Timestamp.valueOf(LocalDateTime.now().minusDays(5))
            );
            jdbcTemplate.update(
                    "INSERT INTO events (events_id, title, status) VALUES (?, ?, ?)",
                    1L, "이벤트", "ACTIVE"
            );
            jdbcTemplate.update(
                    "INSERT INTO event_participations (users_id, events_id, event_status) VALUES (?, ?, ?)",
                    1L, 1L, "PARTICIPANT"
            );

            var results = jdbcTemplate.queryForList(QUERY);
            assertThat(results).hasSize(1);
        }

        @Test
        @DisplayName("이미 발송된 유저는 제외된다")
        void shouldExcludeAlreadySent() {
            jdbcTemplate.update(
                    "INSERT INTO users (users_id, email, nickname, status, created_date) VALUES (?, ?, ?, ?, ?)",
                    1L, "sent@example.com", "발송완료", "ACTIVE",
                    Timestamp.valueOf(LocalDateTime.now().minusDays(5))
            );
            jdbcTemplate.update(
                    "INSERT INTO email_logs (user_id, recipient, subject, status, target_group) VALUES (?, ?, ?, ?, ?)",
                    1L, "sent@example.com", "제목", "SUCCESS", "first_event_reminder"
            );

            var results = jdbcTemplate.queryForList(QUERY);
            assertThat(results).isEmpty();
        }

        @Test
        @DisplayName("다른 target_group으로 발송된 유저는 제외되지 않는다")
        void shouldNotExcludeDifferentTargetGroup() {
            jdbcTemplate.update(
                    "INSERT INTO users (users_id, email, nickname, status, created_date) VALUES (?, ?, ?, ?, ?)",
                    1L, "other@example.com", "다른그룹", "ACTIVE",
                    Timestamp.valueOf(LocalDateTime.now().minusDays(5))
            );
            jdbcTemplate.update(
                    "INSERT INTO email_logs (user_id, recipient, subject, status, target_group) VALUES (?, ?, ?, ?, ?)",
                    1L, "other@example.com", "제목", "SUCCESS", "dormant_return"
            );

            var results = jdbcTemplate.queryForList(QUERY);
            assertThat(results).hasSize(1);
        }

        @Test
        @DisplayName("INACTIVE 유저는 조회되지 않는다")
        void shouldExcludeInactive() {
            jdbcTemplate.update(
                    "INSERT INTO users (users_id, email, nickname, status, created_date) VALUES (?, ?, ?, ?, ?)",
                    1L, "inactive@example.com", "비활성", "INACTIVE",
                    Timestamp.valueOf(LocalDateTime.now().minusDays(5))
            );

            var results = jdbcTemplate.queryForList(QUERY);
            assertThat(results).isEmpty();
        }
    }

    @Nested
    @DisplayName("DormantReturn SQL 검증")
    class DormantReturnSql {

        private static final String QUERY = """
                SELECT u.users_id, u.email, u.nickname
                FROM users u
                WHERE u.status = 'ACTIVE'
                  AND COALESCE(
                      (SELECT MAX(rt.last_used_at) FROM refresh_token rt WHERE rt.users_id = u.users_id),
                      u.created_date
                  ) < DATE_SUB(NOW(), INTERVAL 30 DAY)
                  AND NOT EXISTS (
                      SELECT 1 FROM email_logs el
                      WHERE el.user_id = u.users_id AND el.target_group = 'dormant_return'
                  )
                ORDER BY u.users_id
                """;

        @Test
        @DisplayName("35일 전 가입, refresh_token 없는 유저가 조회된다")
        void shouldSelectDormantUserWithNoToken() {
            jdbcTemplate.update(
                    "INSERT INTO users (users_id, email, nickname, status, created_date) VALUES (?, ?, ?, ?, ?)",
                    1L, "dormant@example.com", "휴면유저", "ACTIVE",
                    Timestamp.valueOf(LocalDateTime.now().minusDays(35))
            );

            var results = jdbcTemplate.queryForList(QUERY);
            assertThat(results).hasSize(1);
            assertThat(results.get(0).get("email")).isEqualTo("dormant@example.com");
        }

        @Test
        @DisplayName("30일 미만 마지막 접속 유저는 조회되지 않는다 (경계값)")
        void shouldNotSelectExactly30DaysUser() {
            jdbcTemplate.update(
                    "INSERT INTO users (users_id, email, nickname, status, created_date) VALUES (?, ?, ?, ?, ?)",
                    1L, "boundary@example.com", "경계유저", "ACTIVE",
                    Timestamp.valueOf(LocalDateTime.now().minusDays(60))
            );
            jdbcTemplate.update(
                    "INSERT INTO refresh_token (users_id, token, last_used_at) VALUES (?, ?, ?)",
                    1L, "token", Timestamp.valueOf(LocalDateTime.now().minusDays(30).plusHours(1))
            );

            var results = jdbcTemplate.queryForList(QUERY);
            assertThat(results).isEmpty();
        }

        @Test
        @DisplayName("31일 전 마지막 접속 유저는 조회된다")
        void shouldSelect31DaysUser() {
            jdbcTemplate.update(
                    "INSERT INTO users (users_id, email, nickname, status, created_date) VALUES (?, ?, ?, ?, ?)",
                    1L, "old@example.com", "오래된유저", "ACTIVE",
                    Timestamp.valueOf(LocalDateTime.now().minusDays(60))
            );
            jdbcTemplate.update(
                    "INSERT INTO refresh_token (users_id, token, last_used_at) VALUES (?, ?, ?)",
                    1L, "token", Timestamp.valueOf(LocalDateTime.now().minusDays(31))
            );

            var results = jdbcTemplate.queryForList(QUERY);
            assertThat(results).hasSize(1);
        }

        @Test
        @DisplayName("여러 refresh_token 중 가장 최근 것이 기준이 된다 (MAX)")
        void shouldUseMaxLastUsedAt() {
            jdbcTemplate.update(
                    "INSERT INTO users (users_id, email, nickname, status, created_date) VALUES (?, ?, ?, ?, ?)",
                    1L, "multi@example.com", "다중토큰", "ACTIVE",
                    Timestamp.valueOf(LocalDateTime.now().minusDays(60))
            );
            jdbcTemplate.update(
                    "INSERT INTO refresh_token (users_id, token, last_used_at) VALUES (?, ?, ?)",
                    1L, "oldToken", Timestamp.valueOf(LocalDateTime.now().minusDays(50))
            );
            jdbcTemplate.update(
                    "INSERT INTO refresh_token (users_id, token, last_used_at) VALUES (?, ?, ?)",
                    1L, "recentToken", Timestamp.valueOf(LocalDateTime.now().minusDays(10))
            );

            var results = jdbcTemplate.queryForList(QUERY);
            assertThat(results).isEmpty();
        }

        @Test
        @DisplayName("이미 발송된 유저는 제외된다")
        void shouldExcludeAlreadySent() {
            jdbcTemplate.update(
                    "INSERT INTO users (users_id, email, nickname, status, created_date) VALUES (?, ?, ?, ?, ?)",
                    1L, "sent@example.com", "발송완료", "ACTIVE",
                    Timestamp.valueOf(LocalDateTime.now().minusDays(35))
            );
            jdbcTemplate.update(
                    "INSERT INTO email_logs (user_id, recipient, subject, status, target_group) VALUES (?, ?, ?, ?, ?)",
                    1L, "sent@example.com", "제목", "SUCCESS", "dormant_return"
            );

            var results = jdbcTemplate.queryForList(QUERY);
            assertThat(results).isEmpty();
        }
    }

    @Nested
    @DisplayName("VipThanks SQL 검증")
    class VipThanksSql {

        private static final String QUERY = """
                SELECT u.users_id, u.email, u.nickname
                FROM users u
                WHERE u.status = 'ACTIVE'
                  AND (
                      SELECT COUNT(ep.event_participations_id)
                      FROM event_participations ep
                      WHERE ep.users_id = u.users_id
                        AND ep.event_status IN ('CREATOR', 'CREATOR_AND_PARTICIPANT')
                  ) >= 5
                  AND NOT EXISTS (
                      SELECT 1 FROM email_logs el
                      WHERE el.user_id = u.users_id AND el.target_group = 'vip_thanks'
                  )
                ORDER BY u.users_id
                """;

        @Test
        @DisplayName("5개 이벤트 CREATOR 유저가 조회된다")
        void shouldSelectUserWith5Events() {
            jdbcTemplate.update(
                    "INSERT INTO users (users_id, email, nickname, status) VALUES (?, ?, ?, ?)",
                    1L, "vip@example.com", "VIP", "ACTIVE"
            );
            for (int i = 1; i <= 5; i++) {
                jdbcTemplate.update(
                        "INSERT INTO events (events_id, title, status) VALUES (?, ?, ?)",
                        (long) i, "이벤트" + i, "ACTIVE"
                );
                jdbcTemplate.update(
                        "INSERT INTO event_participations (users_id, events_id, event_status) VALUES (?, ?, ?)",
                        1L, (long) i, "CREATOR"
                );
            }

            var results = jdbcTemplate.queryForList(QUERY);
            assertThat(results).hasSize(1);
        }

        @Test
        @DisplayName("4개 이벤트 유저는 조회되지 않는다 (경계값)")
        void shouldNotSelectUserWith4Events() {
            jdbcTemplate.update(
                    "INSERT INTO users (users_id, email, nickname, status) VALUES (?, ?, ?, ?)",
                    1L, "almost@example.com", "아쉬운유저", "ACTIVE"
            );
            for (int i = 1; i <= 4; i++) {
                jdbcTemplate.update(
                        "INSERT INTO events (events_id, title, status) VALUES (?, ?, ?)",
                        (long) i, "이벤트" + i, "ACTIVE"
                );
                jdbcTemplate.update(
                        "INSERT INTO event_participations (users_id, events_id, event_status) VALUES (?, ?, ?)",
                        1L, (long) i, "CREATOR"
                );
            }

            var results = jdbcTemplate.queryForList(QUERY);
            assertThat(results).isEmpty();
        }

        @Test
        @DisplayName("PARTICIPANT로만 참여한 유저는 제외된다")
        void shouldExcludeParticipantOnly() {
            jdbcTemplate.update(
                    "INSERT INTO users (users_id, email, nickname, status) VALUES (?, ?, ?, ?)",
                    1L, "participant@example.com", "참여자", "ACTIVE"
            );
            for (int i = 1; i <= 10; i++) {
                jdbcTemplate.update(
                        "INSERT INTO events (events_id, title, status) VALUES (?, ?, ?)",
                        (long) i, "이벤트" + i, "ACTIVE"
                );
                jdbcTemplate.update(
                        "INSERT INTO event_participations (users_id, events_id, event_status) VALUES (?, ?, ?)",
                        1L, (long) i, "PARTICIPANT"
                );
            }

            var results = jdbcTemplate.queryForList(QUERY);
            assertThat(results).isEmpty();
        }

        @Test
        @DisplayName("CREATOR_AND_PARTICIPANT도 카운트에 포함된다")
        void shouldCountCreatorAndParticipant() {
            jdbcTemplate.update(
                    "INSERT INTO users (users_id, email, nickname, status) VALUES (?, ?, ?, ?)",
                    1L, "mixed@example.com", "혼합유저", "ACTIVE"
            );
            for (int i = 1; i <= 3; i++) {
                jdbcTemplate.update(
                        "INSERT INTO events (events_id, title, status) VALUES (?, ?, ?)",
                        (long) i, "이벤트" + i, "ACTIVE"
                );
                jdbcTemplate.update(
                        "INSERT INTO event_participations (users_id, events_id, event_status) VALUES (?, ?, ?)",
                        1L, (long) i, "CREATOR"
                );
            }
            for (int i = 4; i <= 5; i++) {
                jdbcTemplate.update(
                        "INSERT INTO events (events_id, title, status) VALUES (?, ?, ?)",
                        (long) i, "이벤트" + i, "ACTIVE"
                );
                jdbcTemplate.update(
                        "INSERT INTO event_participations (users_id, events_id, event_status) VALUES (?, ?, ?)",
                        1L, (long) i, "CREATOR_AND_PARTICIPANT"
                );
            }

            var results = jdbcTemplate.queryForList(QUERY);
            assertThat(results).hasSize(1);
        }
    }

    @Nested
    @DisplayName("EventCompletion SQL 검증")
    class EventCompletionSql {

        private static final String QUERY = """
                SELECT u.users_id, u.email, u.nickname
                FROM users u
                WHERE u.status = 'ACTIVE'
                  AND EXISTS (
                      SELECT 1 FROM event_participations ep
                      JOIN events e ON e.events_id = ep.events_id
                      WHERE ep.users_id = u.users_id
                        AND ep.event_status IN ('CREATOR', 'CREATOR_AND_PARTICIPANT')
                        AND e.status = 'ACTIVE'
                        AND e.created_date < DATE_SUB(NOW(), INTERVAL 7 DAY)
                  )
                  AND NOT EXISTS (
                      SELECT 1 FROM email_logs el
                      WHERE el.user_id = u.users_id AND el.target_group = 'event_completion'
                  )
                ORDER BY u.users_id
                """;

        @Test
        @DisplayName("이벤트 생성 후 8일 지난 CREATOR가 조회된다")
        void shouldSelectCreatorWith8DayOldEvent() {
            jdbcTemplate.update(
                    "INSERT INTO users (users_id, email, nickname, status) VALUES (?, ?, ?, ?)",
                    1L, "creator@example.com", "생성자", "ACTIVE"
            );
            jdbcTemplate.update(
                    "INSERT INTO events (events_id, title, status, created_date) VALUES (?, ?, ?, ?)",
                    1L, "이벤트", "ACTIVE",
                    Timestamp.valueOf(LocalDateTime.now().minusDays(8))
            );
            jdbcTemplate.update(
                    "INSERT INTO event_participations (users_id, events_id, event_status) VALUES (?, ?, ?)",
                    1L, 1L, "CREATOR"
            );

            var results = jdbcTemplate.queryForList(QUERY);
            assertThat(results).hasSize(1);
        }

        @Test
        @DisplayName("이벤트 생성 후 7일 미만인 경우 조회되지 않는다 (경계값)")
        void shouldNotSelectExactly7DaysEvent() {
            jdbcTemplate.update(
                    "INSERT INTO users (users_id, email, nickname, status) VALUES (?, ?, ?, ?)",
                    1L, "boundary@example.com", "경계유저", "ACTIVE"
            );
            jdbcTemplate.update(
                    "INSERT INTO events (events_id, title, status, created_date) VALUES (?, ?, ?, ?)",
                    1L, "이벤트", "ACTIVE",
                    Timestamp.valueOf(LocalDateTime.now().minusDays(7).plusHours(1))
            );
            jdbcTemplate.update(
                    "INSERT INTO event_participations (users_id, events_id, event_status) VALUES (?, ?, ?)",
                    1L, 1L, "CREATOR"
            );

            var results = jdbcTemplate.queryForList(QUERY);
            assertThat(results).isEmpty();
        }

        @Test
        @DisplayName("이벤트 status가 CONFIRMED이면 제외된다")
        void shouldExcludeConfirmedEvent() {
            jdbcTemplate.update(
                    "INSERT INTO users (users_id, email, nickname, status) VALUES (?, ?, ?, ?)",
                    1L, "user@example.com", "유저", "ACTIVE"
            );
            jdbcTemplate.update(
                    "INSERT INTO events (events_id, title, status, created_date) VALUES (?, ?, ?, ?)",
                    1L, "이벤트", "CONFIRMED",
                    Timestamp.valueOf(LocalDateTime.now().minusDays(10))
            );
            jdbcTemplate.update(
                    "INSERT INTO event_participations (users_id, events_id, event_status) VALUES (?, ?, ?)",
                    1L, 1L, "CREATOR"
            );

            var results = jdbcTemplate.queryForList(QUERY);
            assertThat(results).isEmpty();
        }

        @Test
        @DisplayName("여러 이벤트의 CREATOR라도 EXISTS 덕분에 한 번만 조회된다")
        void shouldReturnDistinctUsers() {
            jdbcTemplate.update(
                    "INSERT INTO users (users_id, email, nickname, status) VALUES (?, ?, ?, ?)",
                    1L, "multi@example.com", "다중이벤트", "ACTIVE"
            );
            for (int i = 1; i <= 3; i++) {
                jdbcTemplate.update(
                        "INSERT INTO events (events_id, title, status, created_date) VALUES (?, ?, ?, ?)",
                        (long) i, "이벤트" + i, "ACTIVE",
                        Timestamp.valueOf(LocalDateTime.now().minusDays(10))
                );
                jdbcTemplate.update(
                        "INSERT INTO event_participations (users_id, events_id, event_status) VALUES (?, ?, ?)",
                        1L, (long) i, "CREATOR"
                );
            }

            var results = jdbcTemplate.queryForList(QUERY);
            assertThat(results).hasSize(1);
        }
    }

    @Nested
    @DisplayName("ParticipantToHost SQL 검증")
    class ParticipantToHostSql {

        private static final String QUERY = """
                SELECT u.users_id, u.email, u.nickname
                FROM users u
                WHERE u.status = 'ACTIVE'
                  AND u.created_date < DATE_SUB(NOW(), INTERVAL 7 DAY)
                  AND EXISTS (
                      SELECT 1 FROM event_participations ep
                      WHERE ep.users_id = u.users_id AND ep.event_status = 'PARTICIPANT'
                  )
                  AND NOT EXISTS (
                      SELECT 1 FROM event_participations ep
                      WHERE ep.users_id = u.users_id
                        AND ep.event_status IN ('CREATOR', 'CREATOR_AND_PARTICIPANT')
                  )
                  AND NOT EXISTS (
                      SELECT 1 FROM email_logs el
                      WHERE el.user_id = u.users_id AND el.target_group = 'participant_to_host'
                  )
                ORDER BY u.users_id
                """;

        @Test
        @DisplayName("가입 10일 전, PARTICIPANT만인 유저가 조회된다")
        void shouldSelectParticipantOnlyUser() {
            jdbcTemplate.update(
                    "INSERT INTO users (users_id, email, nickname, status, created_date) VALUES (?, ?, ?, ?, ?)",
                    1L, "participant@example.com", "참여자", "ACTIVE",
                    Timestamp.valueOf(LocalDateTime.now().minusDays(10))
            );
            jdbcTemplate.update(
                    "INSERT INTO events (events_id, title, status) VALUES (?, ?, ?)",
                    1L, "이벤트", "ACTIVE"
            );
            jdbcTemplate.update(
                    "INSERT INTO event_participations (users_id, events_id, event_status) VALUES (?, ?, ?)",
                    1L, 1L, "PARTICIPANT"
            );

            var results = jdbcTemplate.queryForList(QUERY);
            assertThat(results).hasSize(1);
        }

        @Test
        @DisplayName("가입 7일 미만인 유저는 조회되지 않는다 (경계값)")
        void shouldNotSelectExactly7DaysUser() {
            jdbcTemplate.update(
                    "INSERT INTO users (users_id, email, nickname, status, created_date) VALUES (?, ?, ?, ?, ?)",
                    1L, "boundary@example.com", "경계유저", "ACTIVE",
                    Timestamp.valueOf(LocalDateTime.now().minusDays(7).plusHours(1))
            );
            jdbcTemplate.update(
                    "INSERT INTO events (events_id, title, status) VALUES (?, ?, ?)",
                    1L, "이벤트", "ACTIVE"
            );
            jdbcTemplate.update(
                    "INSERT INTO event_participations (users_id, events_id, event_status) VALUES (?, ?, ?)",
                    1L, 1L, "PARTICIPANT"
            );

            var results = jdbcTemplate.queryForList(QUERY);
            assertThat(results).isEmpty();
        }

        @Test
        @DisplayName("CREATOR 경험이 있으면 제외된다")
        void shouldExcludeUsersWithCreatorExperience() {
            jdbcTemplate.update(
                    "INSERT INTO users (users_id, email, nickname, status, created_date) VALUES (?, ?, ?, ?, ?)",
                    1L, "mixed@example.com", "복합유저", "ACTIVE",
                    Timestamp.valueOf(LocalDateTime.now().minusDays(10))
            );
            jdbcTemplate.update(
                    "INSERT INTO events (events_id, title, status) VALUES (?, ?, ?)",
                    1L, "참여이벤트", "ACTIVE"
            );
            jdbcTemplate.update(
                    "INSERT INTO events (events_id, title, status) VALUES (?, ?, ?)",
                    2L, "생성이벤트", "ACTIVE"
            );
            jdbcTemplate.update(
                    "INSERT INTO event_participations (users_id, events_id, event_status) VALUES (?, ?, ?)",
                    1L, 1L, "PARTICIPANT"
            );
            jdbcTemplate.update(
                    "INSERT INTO event_participations (users_id, events_id, event_status) VALUES (?, ?, ?)",
                    1L, 2L, "CREATOR"
            );

            var results = jdbcTemplate.queryForList(QUERY);
            assertThat(results).isEmpty();
        }

        @Test
        @DisplayName("참여 이력 없는 유저는 제외된다")
        void shouldExcludeNonParticipant() {
            jdbcTemplate.update(
                    "INSERT INTO users (users_id, email, nickname, status, created_date) VALUES (?, ?, ?, ?, ?)",
                    1L, "noevent@example.com", "미참여", "ACTIVE",
                    Timestamp.valueOf(LocalDateTime.now().minusDays(10))
            );

            var results = jdbcTemplate.queryForList(QUERY);
            assertThat(results).isEmpty();
        }
    }

    @Nested
    @DisplayName("FirstConfirmCongrats SQL 검증")
    class FirstConfirmCongratsSql {

        private static final String QUERY = """
                SELECT u.users_id, u.email, u.nickname
                FROM users u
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
                ORDER BY u.users_id
                """;

        @Test
        @DisplayName("확정 시점이 1~2일 전인 CONFIRMED 이벤트 CREATOR가 조회된다")
        void shouldSelectRecentlyConfirmedCreator() {
            jdbcTemplate.update(
                    "INSERT INTO users (users_id, email, nickname, status) VALUES (?, ?, ?, ?)",
                    1L, "congrats@example.com", "축하유저", "ACTIVE"
            );
            jdbcTemplate.update(
                    "INSERT INTO events (events_id, title, status, confirmed_at) VALUES (?, ?, ?, ?)",
                    1L, "확정이벤트", "CONFIRMED",
                    Timestamp.valueOf(LocalDateTime.now().minusHours(36))
            );
            jdbcTemplate.update(
                    "INSERT INTO event_participations (users_id, events_id, event_status) VALUES (?, ?, ?)",
                    1L, 1L, "CREATOR"
            );

            var results = jdbcTemplate.queryForList(QUERY);
            assertThat(results).hasSize(1);
        }

        @Test
        @DisplayName("확정 시점이 12시간 전이면 제외된다 (너무 최근)")
        void shouldExcludeTooRecentConfirmation() {
            jdbcTemplate.update(
                    "INSERT INTO users (users_id, email, nickname, status) VALUES (?, ?, ?, ?)",
                    1L, "recent@example.com", "최근유저", "ACTIVE"
            );
            jdbcTemplate.update(
                    "INSERT INTO events (events_id, title, status, confirmed_at) VALUES (?, ?, ?, ?)",
                    1L, "최근이벤트", "CONFIRMED",
                    Timestamp.valueOf(LocalDateTime.now().minusHours(12))
            );
            jdbcTemplate.update(
                    "INSERT INTO event_participations (users_id, events_id, event_status) VALUES (?, ?, ?)",
                    1L, 1L, "CREATOR"
            );

            var results = jdbcTemplate.queryForList(QUERY);
            assertThat(results).isEmpty();
        }

        @Test
        @DisplayName("확정 시점이 3일 전이면 제외된다 (너무 오래됨)")
        void shouldExcludeTooOldConfirmation() {
            jdbcTemplate.update(
                    "INSERT INTO users (users_id, email, nickname, status) VALUES (?, ?, ?, ?)",
                    1L, "old@example.com", "오래된유저", "ACTIVE"
            );
            jdbcTemplate.update(
                    "INSERT INTO events (events_id, title, status, confirmed_at) VALUES (?, ?, ?, ?)",
                    1L, "오래된이벤트", "CONFIRMED",
                    Timestamp.valueOf(LocalDateTime.now().minusDays(3))
            );
            jdbcTemplate.update(
                    "INSERT INTO event_participations (users_id, events_id, event_status) VALUES (?, ?, ?)",
                    1L, 1L, "CREATOR"
            );

            var results = jdbcTemplate.queryForList(QUERY);
            assertThat(results).isEmpty();
        }

        @Test
        @DisplayName("ACTIVE 상태 이벤트는 제외된다")
        void shouldExcludeActiveEvent() {
            jdbcTemplate.update(
                    "INSERT INTO users (users_id, email, nickname, status) VALUES (?, ?, ?, ?)",
                    1L, "user@example.com", "유저", "ACTIVE"
            );
            jdbcTemplate.update(
                    "INSERT INTO events (events_id, title, status, confirmed_at) VALUES (?, ?, ?, ?)",
                    1L, "미확정이벤트", "ACTIVE",
                    Timestamp.valueOf(LocalDateTime.now().minusHours(36))
            );
            jdbcTemplate.update(
                    "INSERT INTO event_participations (users_id, events_id, event_status) VALUES (?, ?, ?)",
                    1L, 1L, "CREATOR"
            );

            var results = jdbcTemplate.queryForList(QUERY);
            assertThat(results).isEmpty();
        }

        @Test
        @DisplayName("PARTICIPANT만인 유저는 제외된다")
        void shouldExcludeParticipantOnly() {
            jdbcTemplate.update(
                    "INSERT INTO users (users_id, email, nickname, status) VALUES (?, ?, ?, ?)",
                    1L, "participant@example.com", "참여자", "ACTIVE"
            );
            jdbcTemplate.update(
                    "INSERT INTO events (events_id, title, status, confirmed_at) VALUES (?, ?, ?, ?)",
                    1L, "확정이벤트", "CONFIRMED",
                    Timestamp.valueOf(LocalDateTime.now().minusHours(36))
            );
            jdbcTemplate.update(
                    "INSERT INTO event_participations (users_id, events_id, event_status) VALUES (?, ?, ?)",
                    1L, 1L, "PARTICIPANT"
            );

            var results = jdbcTemplate.queryForList(QUERY);
            assertThat(results).isEmpty();
        }
    }
}
