package org.openreferee.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

class ClamdVirusScannerTest {

    @Test
    void parsesReplies() throws IOException {
        assertThat(ClamdVirusScanner.parse("stream: OK").clean()).isTrue();
        var infected = ClamdVirusScanner.parse("stream: Eicar-Signature FOUND");
        assertThat(infected.clean()).isFalse();
        assertThat(infected.signature()).isEqualTo("Eicar-Signature");
        assertThatThrownBy(() -> ClamdVirusScanner.parse("INSTREAM size limit exceeded. ERROR"))
                .isInstanceOf(IOException.class);
    }

    @Test
    void streamsContentInChunksAndReadsTheVerdict() throws Exception {
        byte[] content = new byte[200_000];
        content[150_000] = 'X';
        try (ServerSocket server = new ServerSocket(0)) {
            CompletableFuture<byte[]> received = CompletableFuture.supplyAsync(() -> fakeClamd(server, "stream: OK"));
            var scanner = new ClamdVirusScanner("localhost", server.getLocalPort(), Duration.ofSeconds(5));
            assertThat(scanner.scan(new ByteArrayInputStream(content)).clean()).isTrue();
            assertThat(received.get()).isEqualTo(content);
        }
    }

    @Test
    void reportsInfectedContent() throws Exception {
        try (ServerSocket server = new ServerSocket(0)) {
            CompletableFuture.runAsync(() -> fakeClamd(server, "stream: Win.Test.EICAR_HDB-1 FOUND"));
            var scanner = new ClamdVirusScanner("localhost", server.getLocalPort(), Duration.ofSeconds(5));
            var result = scanner.scan(new ByteArrayInputStream("anything".getBytes(StandardCharsets.US_ASCII)));
            assertThat(result.clean()).isFalse();
            assertThat(result.signature()).isEqualTo("Win.Test.EICAR_HDB-1");
        }
    }

    @Test
    void failsWhenClamdIsUnreachable() throws Exception {
        int port;
        try (ServerSocket s = new ServerSocket(0)) {
            port = s.getLocalPort();
        }
        var scanner = new ClamdVirusScanner("localhost", port, Duration.ofSeconds(2));
        assertThatThrownBy(() -> scanner.scan(new ByteArrayInputStream(new byte[1]))).isInstanceOf(IOException.class);
    }

    /** Accepts one INSTREAM session, returns the streamed bytes and sends the given reply. */
    private static byte[] fakeClamd(ServerSocket server, String reply) {
        try (Socket socket = server.accept()) {
            var in = new DataInputStream(socket.getInputStream());
            byte[] command = in.readNBytes("zINSTREAM\0".length());
            assertThat(new String(command, StandardCharsets.US_ASCII)).isEqualTo("zINSTREAM\0");
            var data = new ByteArrayOutputStream();
            int length;
            while ((length = in.readInt()) > 0) {
                data.write(in.readNBytes(length));
            }
            socket.getOutputStream().write((reply + "\0").getBytes(StandardCharsets.US_ASCII));
            return data.toByteArray();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }
}
