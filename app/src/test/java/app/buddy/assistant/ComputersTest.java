package app.buddy.assistant;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Base64;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** 041: what a computer's address may look like, and Buddy's key for computers. No real key is in here. */
public class ComputersTest {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private static String parsed(String where) {
        Computers.Computer m = Computers.parse("desk", where);
        return m == null ? null : m.user + " " + m.host + " " + m.port;
    }

    @Test
    public void anAddressIsUserAtHostWithAnOptionalPort() {
        assertEquals("n mac.tail.ts.net 22", parsed("n@mac.tail.ts.net"));
        assertEquals("n mac 2222", parsed("n@mac:2222"));
        assertEquals("n fd7a::1 22", parsed("n@fd7a::1"));
        assertEquals("n fd7a::1 2222", parsed("n@[fd7a::1]:2222"));
        assertEquals("n@[fd7a::1]:2222", Computers.parse("desk", "n@[fd7a::1]:2222").where());
        assertEquals("n@fd7a::1", Computers.parse("desk", "n@[fd7a::1]").where());
        assertEquals("n ::1 2222", parsed("n@[::1]:2222"));
        assertEquals("n ::1 22", parsed("n@::1"));
        assertEquals("n ::ffff:10.0.0.1 22", parsed("n@::ffff:10.0.0.1"));
        for (String bad : new String[]{"n@mac:22:0", "n@[mac:22:0]", "n@fd7a:::1", "n@[1:2:3]", "n@::g","mac", "@mac", "n@", "-n@mac", "n n@mac", "n@-oProxyCommand=x", "n@mac:0",
                "n@mac:65536", "n@mac:", "n@mac:ssh", "n@[mac", "n@[mac]22", "n@a@b",
                "n@[mac:0]", "n@[mac]", "n@[mac]:22", "n@[mac:22]:22"}) {
            assertNull(bad, parsed(bad));
        }
    }

    private static void field(DataOutputStream o, byte[] b) throws Exception {
        o.writeInt(b.length);
        o.write(b);
    }

    private static void field(DataOutputStream o, String s) throws Exception {
        field(o, s.getBytes(StandardCharsets.US_ASCII));
    }

    private static byte[] publicBlob(String type) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        DataOutputStream o = new DataOutputStream(out);
        field(o, type);
        field(o, new byte[32]);
        return out.toByteArray();
    }

    /** A file in OpenSSH's format, made up: its private half is zeros. */
    private static String key(String type, String cipher, int cut) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        DataOutputStream o = new DataOutputStream(out);
        o.write("openssh-key-v1\0".getBytes(StandardCharsets.US_ASCII));
        field(o, cipher);
        field(o, cipher.equals("none") ? "none" : "bcrypt");
        field(o, new byte[0]);
        o.writeInt(1);
        field(o, publicBlob(type));
        field(o, new byte[136]);
        byte[] all = java.util.Arrays.copyOf(out.toByteArray(), out.size() - cut);
        return "-----BEGIN OPENSSH PRIVATE KEY-----\n" + Base64.getMimeEncoder(70, new byte[]{'\n'}).encodeToString(all)
                + "\n-----END OPENSSH PRIVATE KEY-----\n";
    }

    private static String line() throws Exception {
        return "ssh-ed25519 " + Base64.getEncoder().encodeToString(publicBlob("ssh-ed25519")) + " buddy-phone";
    }

    @Test
    public void thePublicLineComesFromThePrivateKey() throws Exception {
        String whole = key("ssh-ed25519", "none", 0);
        assertEquals(line(), Computers.publicLine(whole));
        assertNull(Computers.publicLine(key("ssh-ed25519", "none", 40)));
        assertNull(Computers.publicLine(whole.substring(0, whole.indexOf("-----END"))));
        assertNull(Computers.publicLine(key("ssh-rsa", "none", 0)));
        assertNull(Computers.publicLine(key("ssh-ed25519", "aes256-ctr", 0)));
        assertNull(Computers.publicLine("-----BEGIN OPENSSH PRIVATE KEY-----\nnot a key!\n-----END OPENSSH PRIVATE KEY-----"));
        assertNull(Computers.publicLine("hello"));
        assertNull(Computers.publicLine(null));
    }

    @Test
    public void aNewKeyIsSavedOnlyWhenWhole() throws Exception {
        File f = new File(tmp.getRoot(), "computers/key");
        String whole = key("ssh-ed25519", "none", 0);
        for (String out : new String[]{whole.substring(0, 80) + "\n[timed out after 60 s]", "apk: no network\n[exit 1]",
                "-----BEGIN OPENSSH PRIVATE KEY-----\nc2VjcmV0\n-----END OPENSSH PRIVATE KEY-----\n[exit 0]"}) {
            try {
                Computers.publicKey(f, () -> out);
                throw new AssertionError(out);
            } catch (Exception e) {
                assertFalse(e.getMessage(), e.getMessage().contains("apk") || e.getMessage().contains("PRIVATE KEY"));
            }
            assertFalse(f.exists());
        }
        assertEquals(line(), Computers.publicKey(f, () -> whole + "\n[exit 0]"));
        assertEquals(whole, new String(Files.readAllBytes(f.toPath()), StandardCharsets.US_ASCII));
    }

    @Test
    public void aKeyThatIsThereIsNeverReplaced() throws Exception {
        File f = tmp.newFile("key");
        for (String content : new String[]{key("ssh-ed25519", "none", 0), "damaged"}) {
            byte[] before = content.getBytes(StandardCharsets.US_ASCII);
            Files.write(f.toPath(), before);
            String got = null;
            try {
                got = Computers.publicKey(f, () -> {
                    throw new AssertionError("made a new key");
                });
            } catch (Exception e) {
                assertTrue(e.getMessage(), e.getMessage().contains("left as it is"));
            }
            assertEquals(content.equals("damaged") ? null : line(), got);
            assertArrayEquals(before, Files.readAllBytes(f.toPath()));
        }
    }
}
