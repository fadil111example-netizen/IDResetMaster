package com.khusus.deviceidreset.core;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Thin, dependency-free wrapper around the superuser binary.
 *
 * Every call starts a fresh {@code su -c "<script>"} process. This is the most
 * widely supported form across Magisk, KernelSU, SuperSU and the superuser
 * implementations bundled inside virtualised ROMs such as VMOS and Virtual
 * Master, so the app keeps working on as many rooted devices as possible.
 */
public final class SuShell {

    /** Directories where a superuser binary commonly lives. */
    private static final String[] SU_PATHS = {
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/su/bin/su",
            "/system/sbin/su",
            "/vendor/bin/su",
            "/debug_ramdisk/su",
            "/magisk/.core/bin/su",
            "/data/adb/ksu/bin/su",
    };

    private SuShell() {
    }

    public static final class Result {
        public final int code;
        public final String out;
        public final String err;

        public Result(int code, String out, String err) {
            this.code = code;
            this.out = out == null ? "" : out;
            this.err = err == null ? "" : err;
        }

        public boolean ok() {
            return code == 0;
        }

        /** stdout + stderr combined; handy for logging. */
        public String text() {
            if (err.isEmpty()) {
                return out;
            }
            if (out.isEmpty()) {
                return err;
            }
            return out + "\n" + err;
        }
    }

    /** Best-effort check that a superuser binary exists on the filesystem. */
    public static boolean suBinaryPresent() {
        for (String p : SU_PATHS) {
            try {
                if (new File(p).exists()) {
                    return true;
                }
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    /**
     * Runs a script as root synchronously and waits up to {@code timeoutMs}.
     * Never throws: on any failure it returns a Result with code -1.
     */
    public static Result run(String script) {
        return run(script, 60_000L);
    }

    public static Result run(String script, long timeoutMs) {
        if (script == null) {
            return new Result(-1, "", " script");
        }
        Process process = null;
        try {
            ProcessBuilder pb = new ProcessBuilder("su", "-c", script);
            pb.redirectErrorStream(false);
            process = pb.start();

            final Process proc = process;
            OutputStream os = proc.getOutputStream();
            // Close stdin so su/sh pipelines that expect EOF terminate promptly.
            try {
                os.flush();
                os.close();
            } catch (Throwable ignored) {
            }

            final StringBuilder outBuf = new StringBuilder();
            final StringBuilder errBuf = new StringBuilder();
            Thread outReader = drain(proc.getInputStream(), outBuf);
            Thread errReader = drain(proc.getErrorStream(), errBuf);

            boolean finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS);
            if (!finished) {
                process.destroy();
                outReader.join(1500);
                errReader.join(1500);
                return new Result(-2, outBuf.toString(), errBuf.toString().isEmpty()
                        ? "timeout" : errBuf.toString());
            }
            outReader.join(1500);
            errReader.join(1500);
            return new Result(process.exitValue(), outBuf.toString(), errBuf.toString());
        } catch (Throwable t) {
            return new Result(-1, "", "gagal menjalankan su: " + t.getMessage());
        } finally {
            if (process != null) {
                try {
                    process.destroy();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static Thread drain(final InputStream in, final StringBuilder sink) {
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                BufferedReader reader = null;
                try {
                    reader = new BufferedReader(
                            new InputStreamReader(in, StandardCharsets.UTF_8));
                    String line;
                    while ((line = reader.readLine()) != null) {
                        synchronized (sink) {
                            sink.append(line).append('\n');
                        }
                    }
                } catch (Throwable ignored) {
                } finally {
                    if (reader != null) {
                        try {
                            reader.close();
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
        });
        t.setDaemon(true);
        t.start();
        return t;
    }

    /** Helper: run a command and return true when exit code is 0. */
    public static boolean runOk(String command) {
        return run(command).ok();
    }

    /** Helper: split a raw multi-line output into trimmed non-empty lines. */
    public static List<String> lines(String raw) {
        List<String> result = new ArrayList<>();
        if (raw == null) {
            return result;
        }
        for (String l : raw.split("\n")) {
            String s = l.trim();
            if (!s.isEmpty()) {
                result.add(s);
            }
        }
        return result;
    }
}
