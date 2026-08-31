package com.temog.notminelegacy.buildingbridges.effectswirl.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;

import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Hardened launcher for the optional Pillow-backed generated-swirl engine.
 *
 * <p>Both Windows interpreter candidates share one monotonic 35-second deadline, including
 * process termination and drainer joins. Process output is consumed immediately into a bounded
 * tail so a noisy or failed interpreter cannot deadlock on a full pipe or grow boot-time memory
 * without bound. Any failure simply returns control to the native generator.
 */
public final class PythonSwirlGenerator {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static final long TOTAL_TIMEOUT_NANOS = TimeUnit.SECONDS.toNanos(35);
    private static final long MIN_CANDIDATE_NANOS = TimeUnit.SECONDS.toNanos(5);
    private static final long MAX_KILL_WAIT_NANOS = TimeUnit.SECONDS.toNanos(5);
    private static final int OUTPUT_TAIL_BYTES = 8 * 1024;

    private PythonSwirlGenerator() {}

    /**
     * Writes the UTF-8 job file and tries {@code py -3} before bare {@code python}.
     *
     * @return true only when one candidate exits zero. Callers still validate every staged
     *         effect independently because a nonzero script run may have completed other effects.
     */
    public static boolean generate(Path scriptPath, Path jobPath, Path stagingRoot,
                                   List<EffectJob> effects) {
        try {
            writeJob(jobPath, stagingRoot, effects);
        } catch (Exception exception) {
            LOGGER.warn("[BuildingBridges] Could not write Python swirl generation job {}; "
                    + "using the native generator", jobPath, exception);
            return false;
        }

        long deadline = saturatedAdd(System.nanoTime(), TOTAL_TIMEOUT_NANOS);
        List<List<String>> candidates = List.of(
                List.of("py", "-3", scriptPath.toAbsolutePath().normalize().toString(),
                        jobPath.toAbsolutePath().normalize().toString()),
                List.of("python", scriptPath.toAbsolutePath().normalize().toString(),
                        jobPath.toAbsolutePath().normalize().toString())
        );

        for (List<String> command : candidates) {
            if (remainingNanos(deadline) < MIN_CANDIDATE_NANOS) {
                LOGGER.warn("[BuildingBridges] Skipping Python swirl interpreter {} because the "
                        + "shared 35-second deadline has less than five seconds remaining",
                        command.get(0));
                break;
            }
            CandidateResult result = runCandidate(command, deadline);
            if (result.success()) {
                return true;
            }
            if (Thread.currentThread().isInterrupted()) {
                break;
            }
            // Exit 3 means Pillow is unavailable only in this candidate. It deliberately does
            // not suppress the next candidate, which may point at a different Python install.
        }
        return false;
    }

    private static void writeJob(Path jobPath, Path stagingRoot, List<EffectJob> effects)
            throws IOException {
        JsonObject root = new JsonObject();
        root.addProperty("outDir", stagingRoot.toAbsolutePath().normalize().toString());
        root.addProperty("artSpecVersion", GeneratedSwirlArtSpec.ART_SPEC_VERSION);

        JsonArray entries = new JsonArray();
        for (EffectJob effect : effects) {
            JsonObject entry = new JsonObject();
            entry.addProperty("id", effect.id());
            entry.addProperty("safeKey", effect.safeKey());
            entry.addProperty("color", effect.color() & 0xFFFFFF);
            entry.addProperty("category", effect.category());
            if (effect.iconPath() == null) {
                entry.add("iconPath", JsonNull.INSTANCE);
            } else {
                entry.addProperty("iconPath",
                        effect.iconPath().toAbsolutePath().normalize().toString());
            }
            entries.add(entry);
        }
        root.add("effects", entries);

        Files.writeString(jobPath, GSON.toJson(root), StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
                StandardOpenOption.WRITE);
    }

    private static CandidateResult runCandidate(List<String> command, long deadline) {
        Process process = null;
        Thread drainer = null;
        InputStream output = null;
        RingTail tail = new RingTail(OUTPUT_TAIL_BYTES);
        boolean timedOut = false;
        Integer exitCode = null;
        Exception failure = null;

        try {
            process = new ProcessBuilder(command).redirectErrorStream(true).start();
            output = process.getInputStream();
            InputStream capturedOutput = output;
            drainer = new Thread(() -> drain(capturedOutput, tail),
                    "buildingbridges-swirl-python-output");
            drainer.setDaemon(true);
            drainer.start();

            long candidateBudget = remainingNanos(deadline);
            // Reserve part of this candidate's remaining total budget for the mandated
            // destroyForcibly follow-up wait. The process and kill waits together still consume
            // no more than the candidate's share of the one global deadline.
            long killReserve = Math.min(MAX_KILL_WAIT_NANOS, candidateBudget / 5L);
            long waitNanos = candidateBudget - killReserve;
            if (waitNanos <= 0L
                    || !process.waitFor(waitNanos, TimeUnit.NANOSECONDS)) {
                timedOut = true;
                process.destroyForcibly();
                long killWait = Math.min(killReserve, remainingNanos(deadline));
                if (killWait > 0L) {
                    process.waitFor(killWait, TimeUnit.NANOSECONDS);
                }
            }
            if (!process.isAlive()) {
                exitCode = process.exitValue();
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            if (process != null) {
                process.destroyForcibly();
            }
            failure = exception;
        } catch (Exception exception) {
            if (process != null) {
                process.destroyForcibly();
            }
            failure = exception;
        } finally {
            closeQuietly(process == null ? null : process.getOutputStream());
            closeQuietly(output);
            closeQuietly(process == null ? null : process.getErrorStream());
            if (drainer != null) {
                joinWithinDeadline(drainer, deadline);
                if (drainer.isAlive()) {
                    drainer.interrupt();
                }
            }
        }

        if (exitCode != null && exitCode == 0) {
            return new CandidateResult(true);
        }

        String reason = failure != null ? "failed: " + failure.getMessage()
                : timedOut ? "timed out"
                : exitCode == null ? "did not produce an exit code"
                : "exited " + exitCode;
        String outputTail = tail.asString().trim();
        if (outputTail.isEmpty()) {
            outputTail = "<empty>";
        }
        if (failure == null) {
            LOGGER.warn("[BuildingBridges] Python swirl interpreter {} {}; output tail:\n{}",
                    command.get(0), reason, outputTail);
        } else {
            LOGGER.warn("[BuildingBridges] Python swirl interpreter {} {}; output tail:\n{}",
                    command.get(0), reason, outputTail, failure);
        }
        return new CandidateResult(false);
    }

    private static void drain(InputStream input, RingTail tail) {
        byte[] buffer = new byte[1024];
        try {
            int read;
            while ((read = input.read(buffer)) >= 0) {
                if (read > 0) {
                    tail.append(buffer, 0, read);
                }
            }
        } catch (IOException ignored) {
            // Closing the stream at deadline is the normal way to unblock this daemon.
        }
    }

    private static void joinWithinDeadline(Thread thread, long deadline) {
        long remaining = remainingNanos(deadline);
        if (remaining <= 0L) {
            return;
        }
        long millis = TimeUnit.NANOSECONDS.toMillis(remaining);
        int nanos = (int) (remaining - TimeUnit.MILLISECONDS.toNanos(millis));
        try {
            thread.join(millis, nanos);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private static void closeQuietly(AutoCloseable closeable) {
        if (closeable == null) {
            return;
        }
        try {
            closeable.close();
        } catch (Exception ignored) {
            // Cleanup is best-effort after the process result has already been determined.
        }
    }

    private static long remainingNanos(long deadline) {
        return Math.max(0L, deadline - System.nanoTime());
    }

    private static long saturatedAdd(long left, long right) {
        long result = left + right;
        return result < left ? Long.MAX_VALUE : result;
    }

    /** One effect entry in the fixed §6 {@code gen_job.json} schema. */
    public record EffectJob(String id, String safeKey, int color, String category,
                            Path iconPath) {}

    private record CandidateResult(boolean success) {}

    /** Synchronized circular byte tail; UTF-8 replacement handles a split multibyte boundary. */
    private static final class RingTail {
        private final byte[] bytes;
        private int start;
        private int length;

        private RingTail(int capacity) {
            this.bytes = new byte[capacity];
        }

        private synchronized void append(byte[] source, int offset, int count) {
            for (int index = 0; index < count; index++) {
                if (this.length < this.bytes.length) {
                    this.bytes[(this.start + this.length) % this.bytes.length] =
                            source[offset + index];
                    this.length++;
                } else {
                    this.bytes[this.start] = source[offset + index];
                    this.start = (this.start + 1) % this.bytes.length;
                }
            }
        }

        private synchronized String asString() {
            byte[] snapshot = new byte[this.length];
            for (int index = 0; index < this.length; index++) {
                snapshot[index] = this.bytes[(this.start + index) % this.bytes.length];
            }
            return new String(snapshot, StandardCharsets.UTF_8);
        }
    }
}
