package org.openreferee.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class NotificationTest {

    @Test
    void failuresBackOffExponentiallyUpToSixHours() {
        var n = new Notification(null, "a@example.org", NotificationKind.DECISION, "s", "b", null);
        Instant t = Instant.parse("2027-01-01T00:00:00Z");
        n.recordFailure("down", t, 20);
        assertThat(n.getNextAttemptAt()).isEqualTo(t.plus(Duration.ofMinutes(1)));
        n.recordFailure("down", t, 20);
        assertThat(n.getNextAttemptAt()).isEqualTo(t.plus(Duration.ofMinutes(2)));
        for (int i = 0; i < 7; i++) n.recordFailure("down", t, 20);
        assertThat(n.getNextAttemptAt()).isEqualTo(t.plus(Duration.ofMinutes(256)));
        n.recordFailure("down", t, 20);
        assertThat(n.getNextAttemptAt()).isEqualTo(t.plus(Duration.ofHours(6)));
        assertThat(n.getFailedAt()).isNull();
    }

    @Test
    void givesUpAfterTheMaximumAttempts() {
        var n = new Notification(null, "a@example.org", NotificationKind.DECISION, "s", "b", null);
        Instant t = Instant.parse("2027-01-01T00:00:00Z");
        for (int i = 0; i < 9; i++) n.recordFailure("down", t, 10);
        assertThat(n.getFailedAt()).isNull();
        n.recordFailure("x".repeat(2000), t, 10);
        assertThat(n.getFailedAt()).isEqualTo(t);
        assertThat(n.getAttempts()).isEqualTo(10);
        assertThat(n.getLastError()).hasSize(1000);
    }
}
