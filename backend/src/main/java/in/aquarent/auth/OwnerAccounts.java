package in.aquarent.auth;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class OwnerAccounts {
    private static final int ATTEMPT_LIMIT = 5;
    private static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    private final JdbcClient jdbc;
    private final PasswordEncoder passwords;

    OwnerAccounts(JdbcClient jdbc, PasswordEncoder passwords) {
        this.jdbc = jdbc;
        this.passwords = passwords;
    }

    @Transactional
    public void provision(String username, String password) {
        if (jdbc.sql("select exists (select 1 from app_user)").query(Boolean.class).single()) {
            return;
        }
        if (!username.matches("[A-Za-z0-9_.@-]{1,80}") || !validNewPassword(password)
                || "change-this-before-use".equals(password)) {
            throw new IllegalStateException("Set a valid ADMIN_USERNAME and a unique ADMIN_PASSWORD for first startup.");
        }
        jdbc.sql("insert into app_user (username, password_hash) values (?, ?) on conflict do nothing")
                .params(username, passwords.encode(password)).update();
    }

    @Transactional
    public boolean checkLogin(String username, String password) {
        return checkCredentials(username, password, null);
    }

    @Transactional
    public boolean changePassword(String username, String currentPassword, String newPassword) {
        return checkCredentials(username, currentPassword, newPassword);
    }

    static boolean validNewPassword(String password) {
        return password != null && !password.isBlank() && password.codePointCount(0, password.length()) >= 12
                && password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    private boolean checkCredentials(String username, String password, String newPassword) {
        Optional<Owner> result = jdbc.sql("""
                select id, username, password_hash, active, failed_login_count, locked_until
                from app_user for update
                """)
                .query((rs, row) -> new Owner(rs.getLong("id"), rs.getString("username"), rs.getString("password_hash"),
                        rs.getBoolean("active"), rs.getInt("failed_login_count"),
                        rs.getObject("locked_until", OffsetDateTime.class))).optional();
        Instant now = Instant.now();
        if (result.isEmpty()) {
            return false;
        }
        Owner owner = result.get();
        if (!owner.active() || (owner.lockedUntil() != null && owner.lockedUntil().toInstant().isAfter(now))) {
            return false;
        }
        boolean matches = password != null && password.getBytes(StandardCharsets.UTF_8).length <= 72
                && passwords.matches(password, owner.hash());
        if (matches && owner.username().equals(username)) {
            if (newPassword == null) {
                jdbc.sql("update app_user set failed_login_count = 0, locked_until = null where id = ?")
                        .param(owner.id()).update();
            } else {
                jdbc.sql("update app_user set password_hash = ?, failed_login_count = 0, locked_until = null where id = ?")
                        .params(passwords.encode(newPassword), owner.id()).update();
            }
            return true;
        }

        int attempts = owner.lockedUntil() == null ? owner.attempts() + 1 : 1;
        OffsetDateTime lockedUntil = attempts >= ATTEMPT_LIMIT ? now.plus(LOCK_DURATION).atOffset(ZoneOffset.UTC) : null;
        jdbc.sql("update app_user set failed_login_count = :attempts, locked_until = :lockedUntil where id = :id")
                .param("attempts", attempts)
                .param("lockedUntil", lockedUntil, java.sql.Types.TIMESTAMP_WITH_TIMEZONE)
                .param("id", owner.id()).update();
        return false;
    }

    private record Owner(long id, String username, String hash, boolean active, int attempts, OffsetDateTime lockedUntil) {}
}
