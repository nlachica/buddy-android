package app.buddy.assistant;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class WebSocketTest {
    static byte[] client(int first, byte[] data) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeByte(first);
        int n = data.length;
        out.writeByte(128 | (n < 126 ? n : n <= 65535 ? 126 : 127));
        if (n > 65535) out.writeLong(n);
        else if (n >= 126) out.writeShort(n);
        out.writeInt(0x01020304);
        for (int i = 0; i < n; i++) out.writeByte(data[i] ^ (i % 4 + 1));
        return bytes.toByteArray();
    }

    static byte[] server(InputStream stream, int op) throws IOException {
        DataInputStream in = new DataInputStream(stream);
        assertEquals(128 | op, in.readUnsignedByte());
        int n = in.readUnsignedByte();
        assertTrue(n < 128);
        byte[] bytes = new byte[n == 127 ? (int) in.readLong() : n == 126 ? in.readUnsignedShort() : n];
        in.readFully(bytes);
        return bytes;
    }

    private final List<byte[]> sent = new ArrayList<>();

    private String read(int limit, byte[]... frames) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        for (byte[] frame : frames) bytes.write(frame);
        return new WebSocket(new ByteArrayInputStream(bytes.toByteArray()), sent::add).read(limit);
    }

    @Test public void acceptExampleAndAllLengths() throws IOException {
        assertEquals("s3pPLMBiTxaQ9kYGzzhZRbK+xOo=", WebSocket.accept("dGhlIHNhbXBsZSBub25jZQ=="));
        for (int n : new int[]{0, 125, 126, 65535, 65536}) {
            byte[] data = new byte[n];
            Arrays.fill(data, (byte) 'a');
            String text = read(n, client(129, data));
            assertEquals(new String(data, UTF_8), text);
            assertArrayEquals(data, server(new ByteArrayInputStream(WebSocket.text(text)), 1));
        }
        assertTrue(sent.isEmpty());
    }

    @Test public void splitUtf8WithPingAndPong() throws IOException {
        String text = "⌚🎤";
        byte[] data = text.getBytes(UTF_8);
        assertEquals(text, read(7, client(1, Arrays.copyOf(data, 2)), client(137, data),
                client(138, data), client(128, Arrays.copyOfRange(data, 2, 7))));
        assertArrayEquals(data, server(new ByteArrayInputStream(sent.get(0)), 10));
        assertArrayEquals(data, server(new ByteArrayInputStream(WebSocket.text(text)), 1));
    }

    private void closes(int code, byte[]... frames) throws IOException {
        sent.clear();
        assertNull(read(3, frames));
        assertEquals(1, sent.size());
        assertArrayEquals(WebSocket.close(code), sent.get(0));
    }

    @Test public void closeAndProtocolErrors() throws IOException {
        closes(1000, client(136, new byte[]{3, (byte) 232}));
        closes(1002, new byte[]{(byte) 129, 0});
        closes(1002, client(193, new byte[0]));
        closes(1002, client(128, new byte[0]));
        closes(1002, client(9, new byte[0]));
        closes(1003, client(130, new byte[0]));
        closes(1007, client(129, new byte[]{(byte) 255}));
        closes(1009, client(129, new byte[4]));
        closes(1009, client(1, new byte[2]), client(128, new byte[2]));
    }
}
