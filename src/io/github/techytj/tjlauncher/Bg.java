package io.github.techytj.tjlauncher;

import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** One small background thread for network and disk work, and a way back to the UI thread. */
final class Bg {
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "tjlauncher-bg");
        t.setPriority(Thread.MIN_PRIORITY);
        t.setDaemon(true);
        return t;
    });
    static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Bg() {}

    static void run(Runnable r) { WORK.execute(r); }

    static void ui(Runnable r) { MAIN.post(r); }
}
