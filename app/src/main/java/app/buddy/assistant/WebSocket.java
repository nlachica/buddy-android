package app.buddy.assistant;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.function.Consumer;

/** RFC 6455 server, text only. Control frames go through the same writer as replies. */
final class WebSocket {
    private final DataInputStream in;
    private final Consumer<byte[]> send;

    WebSocket(InputStream in, Consumer<byte[]> send) {
        this.in = new DataInputStream(in);
        this.send = send;
    }

    static String accept(String key) {
        try {
            byte[] bytes = (key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(UTF_8);
            return Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    static byte[] text(String message) {
        return frame(1, message.getBytes(UTF_8));
    }

    static byte[] close(int code) {
        return frame(8, new byte[]{(byte) (code >> 8), (byte) code});
    }

    private static byte[] frame(int opcode, byte[] body) {
        int n = body.length;
        ByteBuffer b = ByteBuffer.allocate(n + (n < 126 ? 2 : n <= 65535 ? 4 : 10));
        b.put((byte) (128 | opcode));
        if (n < 126) b.put((byte) n);
        else if (n <= 65535) b.put((byte) 126).putShort((short) n);
        else b.put((byte) 127).putLong(n);
        return b.put(body).array();
    }

    private String fail(int code) {
        send.accept(close(code));
        return null;
    }

    /** One whole message, or null after sending a close. Bound the sum before allocating each fragment. */
    String read(int limit) throws IOException {
        ByteArrayOutputStream parts = null;
        while (true) {
            int first = in.readUnsignedByte(), second = in.readUnsignedByte();
            boolean fin = (first & 128) != 0;
            int op = first & 15;
            if ((first & 112) != 0 || (second & 128) == 0) return fail(1002);
            long n = second & 127;
            if (op >= 8 && (!fin || n > 125)) return fail(1002);
            if (n == 126) {
                n = in.readUnsignedShort();
                if (n < 126) return fail(1002);
            } else if (n == 127) {
                n = in.readLong();
                if (n <= 65535) return fail(1002);
            }
            if (op < 8) {
                if (op == 2) return fail(1003);
                if (op != (parts == null ? 1 : 0)) return fail(1002);
                if (n > limit - (parts == null ? 0 : parts.size())) return fail(1009);
            }
            byte[] mask = new byte[4], data = new byte[(int) n];
            in.readFully(mask);
            in.readFully(data);
            for (int i = 0; i < data.length; i++) data[i] ^= mask[i % 4];
            try {
                if (op == 8) {
                    if (n == 1) return fail(1002);
                    if (n >= 2) {
                        int code = ByteBuffer.wrap(data).getShort() & 65535;
                        if (code < 1000 || code == 1004 || code == 1005 || code == 1006
                                || (code > 1014 && code < 3000) || code >= 5000) return fail(1002);
                        UTF_8.newDecoder().decode(ByteBuffer.wrap(data, 2, data.length - 2));
                    }
                    send.accept(frame(8, data));
                    return null;
                }
                if (op == 9) send.accept(frame(10, data));
                else if (op <= 1) {
                    if (!fin || parts != null) {
                        if (parts == null) parts = new ByteArrayOutputStream();
                        parts.write(data);
                        if (!fin) continue;
                        data = parts.toByteArray();
                    }
                    return UTF_8.newDecoder().decode(ByteBuffer.wrap(data)).toString();
                } else if (op != 10) return fail(1002);
            } catch (CharacterCodingException badText) {
                return fail(1007);
            }
        }
    }
}
