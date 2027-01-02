package org.openreferee.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class FileStorageTest {

    @Test
    void acceptsTheKeysTheApplicationGenerates() {
        for (String key : List.of("submissions/4/v1/3f2a-9c.pdf", "submissions/4/final/ab-cd.tar.gz",
                "venues/2/image-0e1f.png", "quarantine/submissions/4/77aa.bin")) {
            assertThat(FileStorage.checkKey(key)).isEqualTo(key);
        }
    }

    @Test
    void refusesKeysThatCouldLeaveTheStorageArea() {
        for (String key : List.of("../etc/passwd", "submissions/../../x", "/submissions/1/a.pdf", "other/1/a.pdf",
                "submissions//a.pdf", "submissions/.hidden", "quarantine/../submissions/1/a.pdf", "submissions",
                "submissions/1/a b.pdf", "")) {
            assertThatThrownBy(() -> FileStorage.checkKey(key)).as(key).isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> FileStorage.checkKey(null)).isInstanceOf(IllegalArgumentException.class);
    }
}
