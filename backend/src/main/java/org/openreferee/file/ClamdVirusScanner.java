package org.openreferee.file;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * Scans content with a clamd daemon over TCP using its INSTREAM command. clamd's
 * {@code StreamMaxLength} must be at least the maximum upload size.
 */
public class ClamdVirusScanner implements VirusScanner {

    private static final int CHUNK = 64 * 1024;

    private final String host;
    private final int port;
    private final Duration timeout;

    public ClamdVirusScanner(String host, int port, Duration timeout) {
        this.host = host;
        this.port = port;
        this.timeout = timeout;
    }

    @Override
    public Result scan(InputStream content) throws IOException {
        try (Socket socket = new Socket()) {
            int millis = Math.toIntExact(timeout.toMillis());
            socket.connect(new InetSocketAddress(host, port), millis);
            socket.setSoTimeout(millis);
            var out = new DataOutputStream(socket.getOutputStream());
            out.write("zINSTREAM\0".getBytes(StandardCharsets.US_ASCII));
            byte[] buffer = new byte[CHUNK];
            int n;
            while ((n = content.read(buffer)) > 0) {
                out.writeInt(n);
                out.write(buffer, 0, n);
            }
            out.writeInt(0);
            out.flush();
            return parse(readReply(socket.getInputStream()));
        }
    }

    /** Parses a reply such as {@code stream: OK} or {@code stream: Eicar-Signature FOUND}. */
    static Result parse(String reply) throws IOException {
        String body = reply.startsWith("stream: ") ? reply.substring("stream: ".length()) : reply;
        if (body.equals("OK")) {
            return Result.CLEAN;
        }
        if (body.endsWith(" FOUND")) {
            return Result.infected(body.substring(0, body.length() - " FOUND".length()));
        }
        throw new IOException("clamd error: " + reply);
    }

    private static String readReply(InputStream in) throws IOException {
        var reply = new ByteArrayOutputStream();
        int b;
        while ((b = in.read()) > 0) {
            reply.write(b);
        }
        return reply.toString(StandardCharsets.US_ASCII).trim();
    }
}
