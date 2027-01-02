package org.openreferee.file;

import jakarta.servlet.MultipartConfigElement;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import javax.imageio.ImageIO;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.servlet.autoconfigure.MultipartProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Confines uploaded content on this server's file system to one directory. The servlet container
 * spools multipart uploads there and nowhere else; everything the application keeps goes to the
 * object store ({@link FileStorage}). Image decoding is told not to use cache files, and PDFs and
 * archives are inspected in memory, so no other code writes uploaded bytes to disk.
 */
@Configuration
public class UploadSandbox {

    /**
     * The multipart settings from {@code spring.servlet.multipart}, spooling into the sandbox. The
     * servlet container asks for this while it starts, before the rest of the configuration is
     * final, so it reads only the one setting it needs rather than binding {@code OpenRefereeProperties}
     * early, which would freeze every other {@code openreferee.*} setting at that point.
     */
    @Bean
    MultipartConfigElement multipartConfigElement(
            @Value("${openreferee.uploads.temp-dir:}") String tempDir, MultipartProperties multipart) {
        ImageIO.setUseCache(false);
        Path dir = prepare(tempDir);
        return new MultipartConfigElement(dir.toString(), multipart.getMaxFileSize().toBytes(),
                multipart.getMaxRequestSize().toBytes(), 0);
    }

    /**
     * Creates the directory if needed, readable and writable by this process only, and refuses one
     * that is a symbolic link or not a directory.
     */
    static Path prepare(String configured) {
        if (configured == null || configured.isBlank()) {
            configured = System.getProperty("java.io.tmpdir") + "/openreferee-uploads";
        }
        Path dir = Path.of(configured).toAbsolutePath().normalize();
        try {
            if (Files.isSymbolicLink(dir)) {
                throw new IllegalStateException("The upload directory must not be a symbolic link: " + dir);
            }
            boolean posix = FileSystems.getDefault().supportedFileAttributeViews().contains("posix");
            if (!Files.exists(dir, LinkOption.NOFOLLOW_LINKS)) {
                if (posix) {
                    Files.createDirectories(dir, PosixFilePermissions.asFileAttribute(
                            PosixFilePermissions.fromString("rwx------")));
                } else {
                    Files.createDirectories(dir);
                }
            }
            if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) {
                throw new IllegalStateException("The upload directory is not a directory: " + dir);
            }
            if (posix) {
                Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("rwx------"));
            }
            return dir;
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot prepare the upload directory " + dir, e);
        }
    }
}
