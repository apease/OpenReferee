package org.openreferee.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class UploadSandboxTest {

    @TempDir
    Path temp;

    @Test
    void createsAnOwnerOnlyDirectory() throws Exception {
        Path dir = UploadSandbox.prepare(temp.resolve("uploads").toString());
        assertThat(dir).isDirectory();
        assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(dir))).isEqualTo("rwx------");
    }

    @Test
    void tightensAnExistingDirectory() throws Exception {
        Path existing = Files.createDirectory(temp.resolve("open"));
        Files.setPosixFilePermissions(existing, PosixFilePermissions.fromString("rwxrwxrwx"));
        UploadSandbox.prepare(existing.toString());
        assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(existing))).isEqualTo("rwx------");
    }

    @Test
    void refusesLinksAndFiles() throws Exception {
        Path target = Files.createDirectory(temp.resolve("target"));
        Path link = Files.createSymbolicLink(temp.resolve("link"), target);
        assertThatThrownBy(() -> UploadSandbox.prepare(link.toString())).isInstanceOf(IllegalStateException.class);
        Path file = Files.createFile(temp.resolve("file"));
        assertThatThrownBy(() -> UploadSandbox.prepare(file.toString())).isInstanceOf(IllegalStateException.class);
    }
}
