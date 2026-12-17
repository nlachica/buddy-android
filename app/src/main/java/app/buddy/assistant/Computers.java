package app.buddy.assistant;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Computers agents can work on: the user's own computers, reached over SSH from Buddy's Linux (Settings → Other
 * devices). Buddy makes one key for them; the user adds its public half to each computer's authorized_keys.
 *
 * The private key is kept out of Buddy's Linux, where an agent with Linux tools could copy it: it stays in Buddy's own
 * storage and, for each command, goes through a pipe into an ssh-agent of that command's own, which confirms one use
 * only (ssh-add -c with a confirm program that says yes once, then ends the agent). Another process in Buddy's Linux
 * could still race for that one use; it's kept short, not impossible. Every command shows on an approval card first,
 * except in a Bypass chat (042).
 */
final class Computers {
    private Computers() {
    }

    static final class Computer {
        final String id, name, host, user, mode;
        final int port;

        Computer(String id, String name, String host, String user, int port, String mode) {
            this.id = id;
            this.name = name;
            this.host = host;
            this.user = user;
            this.port = port;
            this.mode = mode;
        }

        String where() { // (an IPv6 address with a port needs its brackets, or the port reads as part of it)
            return user + "@" + (port == 22 ? host : (host.indexOf(':') < 0 ? host : "[" + host + "]") + ":" + port);
        }
    }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("computers", Context.MODE_PRIVATE);
    }

    static synchronized List<Computer> all(Context c) {
        List<Computer> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(c).getString("all", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                out.add(new Computer(o.getString("id"), o.getString("name"), o.getString("host"), o.getString("user"),
                        o.optInt("port", 22), o.optString("mode", "each")));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    static synchronized void save(Context c, List<Computer> list) {
        JSONArray a = new JSONArray();
        try {
            for (Computer m : list) a.put(new JSONObject().put("id", m.id).put("name", m.name).put("host", m.host)
                    .put("user", m.user).put("port", m.port).put("mode", m.mode));
        } catch (Exception ignored) {
        }
        sp(c).edit().putString("all", a.toString()).apply();
    }

    static synchronized void add(Context c, Computer m) {
        List<Computer> list = all(c);
        list.removeIf(o -> o.name.equalsIgnoreCase(m.name));
        list.add(m);
        save(c, list);
    }

    static synchronized void remove(Context c, String id) {
        List<Computer> list = all(c);
        list.removeIf(o -> o.id.equals(id));
        save(c, list);
    }

    static Computer find(Context c, String name) {
        String want = name == null ? "" : name.trim();
        List<Computer> list = all(c);
        for (Computer m : list) if (m.name.equalsIgnoreCase(want)) return m;
        return list.size() == 1 && want.isEmpty() ? list.get(0) : null;
    }

    static String names(Context c) {
        List<String> n = new ArrayList<>();
        for (Computer m : all(c)) n.add("\"" + m.name + "\"");
        return android.text.TextUtils.join(", ", n);
    }

    // ------------------------------------------------------------ the key

    private static File keyFile(Context c) {
        return new File(c.getFilesDir(), "computers/key"); // Buddy's own storage, not Buddy's Linux
    }

    private static final String NO_KEY = "Buddy couldn't make its key for computers. Try again; it takes OpenSSH in "
            + "Buddy's Linux, which may need the network the first time.";
    private static final String BAD_KEY = "Buddy's key for computers can't be read. It is left as it is: every "
            + "computer uses that one key.";
    private static final String BEGIN = "-----BEGIN OPENSSH PRIVATE KEY-----", END = "-----END OPENSSH PRIVATE KEY-----";

    /** Buddy's public key for the computers, made the first time it's asked for (in Buddy's Linux). */
    static String publicKey(Context c) throws Exception {
        return publicKey(keyFile(c), () -> Linux.exec(c, "command -v ssh-keygen >/dev/null || " + Linux.apk(20)
                + "add -q openssh-keygen >/dev/null 2>&1; command -v ssh >/dev/null || " + Linux.apk(20)
                + "add -q openssh-client-default >/dev/null 2>&1; d=$(mktemp -d) && ssh-keygen -q -t ed25519 -N '' "
                + "-C buddy-phone -f $d/k >/dev/null && cat $d/k; rm -rf $d", 60));
    }

    /** As above; make: the script's output. A key that is there is never replaced. */
    static String publicKey(File f, Callable<String> make) throws Exception {
        synchronized (KEY) {
            return keyLine(f, make);
        }
    }

    private static final Object KEY = new Object(); // not the list's lock: making a key can take a minute

    private static String keyLine(File f, Callable<String> make) throws Exception {
        if (f.exists()) {
            String line = savedLine(f);
            if (line == null) throw new Exception(BAD_KEY);
            return line;
        }
        String key = null;
        try {
            String out = make.call();
            int from = out.indexOf(BEGIN), to = out.indexOf(END, from + 1);
            if (from >= 0 && to > from) key = out.substring(from, to + END.length()) + "\n";
        } catch (InterruptedException e) {
            throw e;
        } catch (Exception ignored) { // the fixed text below: raw output could hold the key
        }
        String line = publicLine(key);
        if (line == null) throw new Exception(NO_KEY);
        f.getParentFile().mkdirs();
        File tmp = new File(f.getPath() + ".tmp"); // renamed when whole: a stop halfway leaves no broken key
        try (OutputStream o = new java.io.FileOutputStream(tmp)) {
            o.write(key.getBytes(StandardCharsets.US_ASCII));
        }
        tmp.setReadable(false, false);
        tmp.setReadable(true, true);
        if (!tmp.renameTo(f)) throw new Exception(NO_KEY);
        return line;
    }

    /** The public line of the key that is there; null when there is none or it can't be read. Never makes one. */
    static String savedLine(Context c) {
        return savedLine(keyFile(c));
    }

    private static String savedLine(File f) {
        try {
            return publicLine(new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.US_ASCII));
        } catch (java.io.IOException e) {
            return null;
        }
    }

    /**
     * The authorized_keys line of an unencrypted ed25519 key in OpenSSH's format, which carries its public half in
     * plain text; null for anything else, a cut-off one included.
     */
    static String publicLine(String key) {
        if (key == null) return null;
        int from = key.indexOf(BEGIN), to = key.indexOf(END);
        if (from < 0 || to < from) return null;
        try {
            ByteBuffer b = ByteBuffer.wrap(Base64.getMimeDecoder().decode(key.substring(from + BEGIN.length(), to).trim()));
            byte[] magic = new byte[15];
            b.get(magic);
            if (!"openssh-key-v1\0".equals(new String(magic, StandardCharsets.US_ASCII))) return null;
            if (!"none".equals(text(field(b))) || !"none".equals(text(field(b)))) return null; // encrypted
            field(b); // (the KDF's options)
            if (b.getInt() != 1) return null;
            byte[] pub = field(b);
            field(b); // the private half: all there
            ByteBuffer p = ByteBuffer.wrap(pub);
            if (!"ssh-ed25519".equals(text(field(p))) || field(p).length != 32 || p.hasRemaining()) return null;
            return "ssh-ed25519 " + Base64.getEncoder().encodeToString(pub) + " buddy-phone";
        } catch (RuntimeException e) { // bad base64, or it ends early
            return null;
        }
    }

    private static byte[] field(ByteBuffer b) {
        int n = b.getInt();
        if (n < 0 || n > b.remaining()) throw new IllegalArgumentException();
        byte[] out = new byte[n];
        b.get(out);
        return out;
    }

    private static String text(byte[] b) {
        return new String(b, StandardCharsets.US_ASCII);
    }

    // ------------------------------------------------------------ commands

    private static String quote(String s) {
        return "'" + s.replace("'", "'\\''") + "'";
    }

    /** Runs a command on a computer; its output (stdout and stderr), with the exit code. */
    static String run(Context c, Computer m, String command, int timeoutSec) throws Exception {
        File key = keyFile(c);
        if (!key.isFile()) return "FAILED: Buddy has no key for computers yet: add a computer in Settings → Other devices first.";
        String script = "command -v ssh >/dev/null || " + Linux.apk(20) + "add -q openssh-client-default >/dev/null 2>&1 || "
                + "{ echo 'Could not install the SSH client (openssh-client-default) in Buddy'\\''s Linux.'; exit 255; }\n"
                + "d=$(mktemp -d) && chmod 700 $d || exit 255\n"
                // the confirm program says yes once; a watcher ends the agent 2 s after that use (or after 25 s)
                + "printf '#!/bin/sh\\nmkdir %s/used 2>/dev/null\\n' \"$d\" > $d/once && chmod 700 $d/once\n"
                + "eval $(SSH_ASKPASS=$d/once SSH_ASKPASS_REQUIRE=force DISPLAY=:0 ssh-agent -a $d/sock -s) >/dev/null\n"
                + "ssh-add -q -c - 2>/dev/null </dev/stdin\n"
                + "(i=0; while [ ! -d $d/used ] && [ $i -lt 125 ]; do sleep 0.2; i=$((i+1)); done; sleep 2; "
                + "kill $SSH_AGENT_PID; rm -rf $d) >/dev/null 2>&1 &\n"
                + "mkdir -p /root/.buddy\n"
                // (WarnWeakCrypto=no: Windows' OpenSSH has no post-quantum key exchange yet, and its warning came into every
                // answer as if it were the command's; SSH's real errors still show)
                + "ssh -n -o BatchMode=yes -o WarnWeakCrypto=no -o StrictHostKeyChecking=accept-new -o UserKnownHostsFile=/root/.buddy/computers_known_hosts "
                + "-o ConnectTimeout=15 -o ServerAliveInterval=30 -p " + m.port + " " + quote(m.user + "@" + m.host) + " -- "
                + quote(command) + "\n"
                // (the watcher above is killed with this script when a quick command returns: clean up here too)
                + "s=$?; kill $SSH_AGENT_PID >/dev/null 2>&1; rm -rf $d; exit $s\n";
        Process p = Linux.builder(c, "/bin/sh", "-c", script).start();
        try (OutputStream in = p.getOutputStream()) { // the key, through the pipe only, then the end of it
            in.write(java.nio.file.Files.readAllBytes(key.toPath()));
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Thread reader = new Thread(() -> {
            try (InputStream is = p.getInputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = is.read(buf)) > 0) synchronized (out) {
                    if (out.size() < 400_000) out.write(buf, 0, n);
                }
            } catch (java.io.IOException ignored) {
            }
        });
        reader.start();
        boolean done = p.waitFor(timeoutSec, TimeUnit.SECONDS);
        if (!done) Linux.killTree(p); // (with the ssh it started)
        reader.join(2000);
        String text;
        synchronized (out) {
            text = new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
        if (text.length() > 60_000) text = "[… the first " + (text.length() - 60_000) + " characters left out]\n" + text.substring(text.length() - 60_000);
        return text + (done ? "\n[exit " + p.exitValue() + "]" : "\n[timed out after " + timeoutSec + " s; the command may still run there]");
    }

    /** A quick test that the computer lets Buddy in: null when it does, else what SSH said. */
    static String check(Context c, Computer m) {
        try {
            String r = run(c, m, "echo buddy-ok", 40);
            return r.contains("buddy-ok") ? null : r.replace("\n[exit 255]", "").trim();
        } catch (Exception e) {
            return String.valueOf(e.getMessage());
        }
    }

    static String newId() {
        return Long.toString(System.currentTimeMillis(), 36);
    }

    /** "user@address" or "user@address:port" (IPv6 with a port: user@[address]:port); null when it isn't one. */
    static Computer parse(String name, String where) {
        int at = where.indexOf('@');
        if (at < 0) return null;
        String user = where.substring(0, at), host = where.substring(at + 1), port = "22";
        if (host.startsWith("[")) {
            int close = host.indexOf(']');
            if (close < 0) return null;
            String rest = host.substring(close + 1);
            host = host.substring(1, close);
            if (host.indexOf(':') == host.lastIndexOf(':')) return null; // brackets are for IPv6 (two colons or more)
            if (!rest.isEmpty()) {
                if (!rest.startsWith(":")) return null;
                port = rest.substring(1);
            }
        } else if (host.indexOf(':') >= 0 && host.indexOf(':') == host.lastIndexOf(':')) { // (more: a bare IPv6 address)
            port = host.substring(host.indexOf(':') + 1);
            host = host.substring(0, host.indexOf(':'));
        }
        if (!validUser(user) || !validHost(host) || !port.matches("[0-9]{1,5}")) return null;
        int p = Integer.parseInt(port);
        return p < 1 || p > 65535 ? null : new Computer(newId(), name, host, user, p, "each");
    }

    static boolean validHost(String h) {
        if (h == null) return false;
        if (h.indexOf(':') < 0) return h.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,252}"); // (never "-…": ssh would read an option)
        // with a colon it has to be an IPv6 address; URI reads one strictly and never looks a name up
        if (!h.matches("[0-9A-Fa-f:.]{2,45}")) return false;
        try {
            return new java.net.URI("ssh://[" + h + "]").getHost() != null;
        } catch (java.net.URISyntaxException e) {
            return false;
        }
    }

    static boolean validUser(String u) {
        return u != null && u.matches("[^-@\\s'\"][^@\\s'\"]{0,63}");
    }
}
