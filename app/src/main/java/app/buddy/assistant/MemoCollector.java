package app.buddy.assistant;

import java.util.*;

/** Private, single-worker Original reader. Structural selectors are hypotheses until independently proved. */
final class MemoCollector {
    static final String KEY = "memo-original", APP = "com.memomind.ai.aphrodite";
    static final long INTERVAL = 30 * 60000L;
    static final int LIMIT = 256 * 1024;

    interface Phone {
        long now();
        void schedule(Runnable work, long delay);
        void cancel();
        int version();
        String metrics();
        String launcher();
        String call(String command) throws Exception;
        boolean present(int display);
        boolean elsewhere(int display);
        void listen(Runnable abort);
        boolean quiet();
        void unlisten();
        void waitForPage() throws Exception;
        void release();
    }

    private final Trial trial;
    private final boolean eligible;
    private boolean started;
    private long pendingUntil;
    private final Phone phone;
    private volatile int epoch;
    private boolean active, running, again;
    private long due, retry = 60000;
    String outcome = "disabled";

    MemoCollector(Trial phone, boolean enabled) {
        this.phone = phone;
        trial = phone;
        eligible = enabled;
    }

    synchronized void start() {
        if (started) return;
        started = true;
        if (!trial.held()) return;
        active = true;
        schedule();
    }
    // Only the current generation can change a chat receipt. Manual work and recovery leave it intact.
    private static final class Receipt {
        final String owner, id = UUID.randomUUID().toString();
        final int run, generation;
        boolean waiting = true;
        String phase = "pending", detail = "waiting";
        Receipt(String owner, int run, int generation) {
            this.owner = owner;
            this.run = run;
            this.generation = generation;
        }
        String snapshot() {
            return "request_id=" + id + " phase=" + phase + (detail == null ? ""
                    : ("finished".equals(phase) ? "\nresult=" : " reason=") + detail);
        }
    }
    private Receipt receipt;
    private boolean chatRequest() { return receipt != null && receipt.generation == epoch; }

    synchronized boolean pending() { return pendingUntil > phone.now(); }
    synchronized int pendingGeneration() { return pending() ? epoch : 0; }

    synchronized boolean request(boolean local) {
        if (!local || !available()) return false;
        begin(null, 0);
        return true;
    }
    private boolean available() {
        return eligible && started && !running && !active && !trial.held() && trial.ready();
    }
    private void begin(String owner, int run) {
        epoch++;
        pendingUntil = phone.now() + 300000;
        if (owner != null) receipt = new Receipt(owner, run, epoch);
        due = owner == null ? 0 : pendingUntil;
        retry = 60000;
        again = false;
        active = true;
        schedule();
    }
    synchronized String request(String owner, int run, java.util.function.BooleanSupplier authorized) {
        if (!started || !eligible) return "phase=unavailable";
        if (active || running) {
            if (chatRequest() && receipt.owner.equals(owner)
                    && ("pending".equals(receipt.phase) || "running".equals(receipt.phase)))
                return status(owner, receipt.id, false);
            return "phase=busy";
        }
        if (!available() || !authorized.getAsBoolean()) return "phase=unavailable";
        begin(owner, run);
        return receipt.snapshot();
    }
    synchronized String status(String owner, String id, boolean cancel) {
        if (receipt == null || !receipt.owner.equals(owner) || !receipt.id.equals(id)) return "phase=unavailable";
        if ("pending".equals(receipt.phase)) {
            if (!pending()) return "request_id=" + receipt.id + " phase=expired";
            if (cancel) cancelRequest(epoch);
        } else if (cancel) {
            return receipt.snapshot() + ("running".equals(receipt.phase) ? " cancel=too_late" : " cancel=already_terminal");
        }
        return receipt.snapshot();
    }
    synchronized void runEnded(String owner, int run, boolean success) {
        if (!chatRequest() || !receipt.waiting || !receipt.owner.equals(owner) || receipt.run != run) return;
        if (!success || !pending()) { cancelRequest(epoch); return; }
        receipt.waiting = false;
        due = 0;
        schedule();
    }
    synchronized void controlTaken() {
        if (chatRequest()) cancelRequest(epoch);
    }
    synchronized void cancelRequest(int generation) {
        if (epoch != generation || pendingUntil == 0) return;
        if (chatRequest()) {
            receipt.phase = pending() ? "cancelled" : "expired";
            receipt.detail = null;
        }
        pendingUntil = 0;
        epoch++;
        if (!running) {
            active = false;
            phone.cancel();
        }
    }
    synchronized void stop() {
        started = false;
        receipt = null;
        pendingUntil = 0;
        active = false;
        epoch++;
        phone.cancel();
    }
    synchronized void unlocked() {
        if (!active || chatRequest() && receipt.waiting) return;
        if (running) again = true;
        else {
            due = 0;
            schedule();
        }
    }
    private void schedule() {
        int token = epoch;
        phone.cancel();
        phone.schedule(() -> tick(token), Math.max(0, due - phone.now()));
    }
    private void tick(int token) {
        synchronized (this) {
            if (!active || epoch != token || running) return;
            if (phone.now() < due) { schedule(); return; }
            if (pendingUntil != 0 && !pending()) { cancelRequest(token); return; }
            running = true;
        }
        trialTick(token);
    }

    enum Occupant { EMPTY, UNREADABLE, ORIGINAL, FOREIGN }

    interface Trial extends Phone {
        String conflict();
        Notices notices();
        boolean ready();
        boolean held();
        boolean acquire();
        void releaseHold(boolean reconciled);
        void consume();
        Occupant occupant(int display);
        MemoRecorder.Raw recorder(int display);
        void gesture(MemoRecorder.Node target, MemoRecorder.Move move, Runnable check);
        void report(String result, boolean spent);
        void reconciliation(String status);
    }

    static final class Notices {
        int ongoing, foreground, service, channel;
        void add(String pkg, boolean active, boolean fg, boolean serviceCategory, boolean hasChannel) {
            if (!APP.equals(pkg) || !active) return;
            ongoing++;
            if (fg) foreground++;
            if (serviceCategory) service++;
            if (hasChannel) channel++;
        }
        String reason() {
            return "ongoing_unknown count=" + ongoing + " foreground=" + foreground
                    + " service=" + service + " with_channel=" + channel;
        }
    }

    private final class TrialPass implements MemoRecorder.Screen {
        final int token;
        final long deadline = phone.now() + 30000;
        final MemoRecorder.Result result = new MemoRecorder.Result();
        volatile boolean cancelled;
        boolean listening, acquired, spent, attempted, launched, drawing, reconciling, done;
        int display;
        String helper;

        TrialPass(int token) { this.token = token; }

        void check() {
            if (epoch != token || cancelled) throw new MemoRecorder.Stop("cancelled");
            if (phone.now() >= deadline) throw new MemoRecorder.Stop(drawing ? "launch_timeout" : "timeout");
            String why = trial.conflict();
            if (why != null) throw new MemoRecorder.Stop(why);
            Notices notices = trial.notices();
            if (notices == null) throw new MemoRecorder.Stop("notification_unavailable");
            if (notices.ongoing > 0) throw new MemoRecorder.Stop(notices.reason());
            if (listening && !phone.quiet()) throw new MemoRecorder.Stop("media");
            if (epoch != token || cancelled || (acquired && !trial.held())) throw new MemoRecorder.Stop("cancelled");
        }
        Occupant sample() throws Exception {
            check();
            if (!helper.equals(phone.call("ping")) || mapping(phone.call("list")) != display
                    || display > 0 && !phone.present(display)) throw new MemoRecorder.Stop("mapping");
            if (phone.elsewhere(display == 0 ? -1 : display)) throw new MemoRecorder.Stop("elsewhere");
            Occupant current = display > 0 ? trial.occupant(display) : Occupant.EMPTY;
            check();
            return current;
        }
        void guard(Occupant expected) throws Exception {
            if (sample() != expected) throw new MemoRecorder.Stop("occupied");
        }
        public MemoRecorder.Raw read() throws Exception {
            phone.release();
            phone.waitForPage();
            guard(Occupant.ORIGINAL);
            return trial.recorder(display);
        }
        public void act(MemoRecorder.Node target, MemoRecorder.Move move) throws Exception {
            guard(Occupant.ORIGINAL);
            trial.gesture(target, move, () -> {
                try { guard(Occupant.ORIGINAL); }
                catch (MemoRecorder.Stop reason) { throw reason; }
                catch (Exception e) { throw new MemoRecorder.Stop("mapping"); }
            });
            check();
        }

        void run() throws Exception {
            // A prior process cannot prove ownership again. Only reconcile an absent mapping.
            if (trial.held()) {
                reconciling = true;
                if (mapping(phone.call("list")) != 0 || phone.elsewhere(-1))
                    throw new MemoRecorder.Stop("ownership_unknown");
                if (epoch != token) throw new MemoRecorder.Stop("ownership_unknown");
                trial.releaseHold(true);
                done = true;
                throw new MemoRecorder.Stop("reconciled");
            }
            if (!pending()) { done = true; return; }
            check();
            listening = true;
            phone.listen(() -> cancelled = true);
            check();
            helper = phone.call("ping");
            String[] ping = helper.split(" ", -1);
            require(ping.length == 2 && ping[0].equals(String.valueOf(phone.version())) && positive(ping[1]) > 0);
            String component = phone.launcher(), size = phone.metrics();
            require(component != null && component.startsWith(APP + "/")
                    && component.substring(APP.length()+1).matches("[A-Za-z0-9_.$]+"));
            require(size.matches("[0-9]+\t[0-9]+\t[0-9]+"));
            guard(Occupant.EMPTY);
            if (!trial.acquire()) throw new MemoRecorder.Stop("busy");
            acquired = true;
            guard(Occupant.EMPTY);
            synchronized (MemoCollector.this) {
                if (!started || !pending() || epoch != token) throw new MemoRecorder.Stop("cancelled");
                pendingUntil = 0;
                done = true;
                if (chatRequest()) {
                    receipt.phase = "running";
                    receipt.detail = null;
                }
                trial.consume();
                spent = true;
            }
            guard(Occupant.EMPTY);
            attempted = true;
            display = positive(phone.call("open\t" + KEY + "\t" + size));
            guard(Occupant.EMPTY);
            launched = true;
            require(phone.call("start\t" + KEY + "\t" + component).startsWith("Starting:"));
            drawing = true;
            while (true) {
                Occupant current = sample();
                if (current == Occupant.ORIGINAL) break;
                if (current != Occupant.EMPTY && current != Occupant.UNREADABLE) throw new MemoRecorder.Stop("occupied");
                check();
                phone.waitForPage();
            }
            drawing = false;
            new MemoRecorder(this, result).run();
            guard(Occupant.ORIGINAL);
        }

        void cleanup() throws Exception {
            if (!acquired) return;
            if (attempted) {
                require(trial.held() && helper.equals(phone.call("ping")));
                int mapped = mapping(phone.call("list"));
                if (mapped != 0) {
                    require(display > 0 && mapped == display && phone.present(display));
                    // A slow launch can leave our display empty even after start returns.
                    Occupant occupant = trial.occupant(display);
                    require(occupant == Occupant.EMPTY || launched && occupant == Occupant.ORIGINAL);
                    require("".equals(phone.call("close\t" + KEY)) && mapping(phone.call("list")) == 0);
                }
                require(!phone.elsewhere(-1));
            }
        }
    }

    private void trialTick(int token) {
        TrialPass pass = new TrialPass(token);
        try {
            pass.run();
        } catch (MemoRecorder.Stop reason) {
            pass.result.stop = reason.code;
        } catch (Exception ignored) {
            pass.result.stop = "unavailable";
        } finally {
            String cleanup = "";
            try { phone.release(); } catch (Exception ignored) { cleanup = " nodes=release_failed"; }
            try {
                try { pass.cleanup(); }
                finally { if (pass.listening) phone.unlisten(); }
                if (pass.acquired) trial.releaseHold(false);
            } catch (Exception ignored) {
                pass.done = true;
                cleanup += " cleanup=ownership_unknown";
            }
            String report = null;
            try {
                if (pass.reconciling) {
                    if (!pass.done) trial.reconciliation(pass.result.stop);
                }
                else if (pass.spent || !pass.done && epoch == token) {
                    String value = pass.result.report() + cleanup;
                    trial.report(value, pass.spent);
                    if (MemoRecorder.valid(value)) report = value;
                }
            } catch (RuntimeException ignored) {
                pass.done = true;
            } finally {
                synchronized (this) {
                    running = false;
                    outcome = report == null ? "unavailable" : pass.result.stop;
                    boolean recovering = trial.held();
                    if (chatRequest() && epoch == token && !pass.reconciling) {
                        if (pass.spent && report != null) {
                            receipt.phase = "finished";
                            receipt.detail = report;
                        } else if (pendingUntil != 0 && !pending()) {
                            receipt.phase = "expired";
                            receipt.detail = null;
                        } else if (pass.done || recovering || report == null) {
                            receipt.phase = "unavailable";
                            receipt.detail = null;
                            pass.done = true;
                        } else {
                            receipt.detail = outcome;
                            if (Arrays.asList("no_chat", "policy", "notification_rule", "collision").contains(outcome)) {
                                receipt.phase = "cancelled";
                                pass.done = true;
                            }
                        }
                    }
                    if (recovering || pass.done || !pending()) pendingUntil = 0;
                    active = started && (recovering || pendingUntil != 0);
                    if (active) {
                        due = phone.now() + (again ? 0 : retry);
                        if (!recovering) due = !again && "locked".equals(outcome) ? pendingUntil : Math.min(due, pendingUntil);
                        if (recovering || !chatRequest()) retry = Math.min(INTERVAL, retry * 2);
                        schedule();
                    }
                    again = false;
                }
            }
        }
    }

    static int mapping(String reply) {
        if ("".equals(reply)) return 0;
        Map<String,Integer> ids = new HashMap<>();
        for (String pair : reply.split(" ", -1)) {
            String[] fields = pair.split("=", -1);
            require(fields.length == 2 && fields[0].matches("[A-Za-z0-9_-]{1,64}"));
            int id = positive(fields[1]);
            require(!ids.containsValue(id) && ids.put(fields[0], id) == null);
        }
        return ids.getOrDefault(KEY, 0);
    }
    static int positive(String value) {
        require(value.matches("[1-9][0-9]{0,9}"));
        return Integer.parseInt(value);
    }
    static void require(boolean ok) { if (!ok) throw new IllegalStateException(); }
}
