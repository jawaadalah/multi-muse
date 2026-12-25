package app.pralume.vault;

import android.app.Application;
import android.webkit.WebView;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.io.StringWriter;

/** Crash guard: stack trace terakhir dicatat, ditampilkan saat peluncuran berikut. */
public class PralumeApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        try {
            WebView.setWebContentsDebuggingEnabled(false);
        } catch (Throwable ignored) {
        }
        final Thread.UncaughtExceptionHandler previous =
                Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                StringWriter sw = new StringWriter();
                error.printStackTrace(new PrintWriter(sw));
                File f = new File(getFilesDir(), "crash-last.txt");
                try (FileWriter w = new FileWriter(f)) {
                    w.write(sw.toString());
                }
            } catch (Throwable ignored) {
            }
            if (previous != null) {
                previous.uncaughtException(thread, error);
            } else {
                System.exit(2);
            }
        });
    }
}
