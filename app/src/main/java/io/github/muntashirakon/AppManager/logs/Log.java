// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.logs;

import androidx.annotation.IntDef;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.IOException;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import io.github.muntashirakon.AppManager.BuildConfig;

import static android.util.Log.ASSERT;
import static android.util.Log.DEBUG;
import static android.util.Log.ERROR;
import static android.util.Log.INFO;
import static android.util.Log.VERBOSE;
import static android.util.Log.WARN;

public class Log extends Logger {
    private static final String TAG = Log.class.getSimpleName();

    @IntDef(value = {VERBOSE, DEBUG, INFO, WARN, ERROR, ASSERT})
    @Retention(RetentionPolicy.SOURCE)
    public @interface Level {
    }

    @Nullable
    private static Log sInstance;
    private static final File LOG_FILE;
    private static final DateFormat DATE_FORMAT;

    static {
        DATE_FORMAT = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT);
        File logFile;
        try {
            logFile = new File(getLoggingDirectory(), "am.log");
        } catch (RuntimeException e) {
            // Remote/test side doesn't always have an application context or logging directory.
            logFile = null;
        }
        LOG_FILE = logFile;
        try {
            sInstance = new Log();
        } catch (IOException e) {
            android.util.Log.e(TAG, "Could not initialize the file logger.", e);
        }
    }

    private Log() throws IOException {
        super(LOG_FILE, false);
    }

    public static void v(@Nullable String tag, @Nullable String msg) {
        println(VERBOSE, tag, msg, null);
        android.util.Log.v(tag, msg);
    }

    public static void v(@Nullable String tag, @Nullable String msg, @Nullable Throwable tr) {
        println(VERBOSE, tag, msg, tr);
        android.util.Log.v(tag, msg, tr);
    }

    public static void v(@Nullable String tag, @NonNull String format, Object... args) {
        String msg = formatMessage(format, args);
        println(VERBOSE, tag, msg, null);
        android.util.Log.v(tag, msg);
    }

    public static void v(@Nullable String tag, @Nullable String format, @Nullable Throwable tr, Object... args) {
        String msg = formatMessage(format, args);
        println(VERBOSE, tag, msg, tr);
        android.util.Log.v(tag, msg, tr);
    }

    public static void d(@Nullable String tag, @Nullable String msg) {
        if (BuildConfig.DEBUG) {
            println(DEBUG, tag, msg, null);
            android.util.Log.d(tag, msg);
        }
    }

    public static void d(@Nullable String tag, @Nullable String msg, @Nullable Throwable tr) {
        if (BuildConfig.DEBUG) {
            println(DEBUG, tag, msg, tr);
            android.util.Log.d(tag, msg, tr);
        }
    }

    public static void d(@Nullable String tag, @NonNull String format, Object... args) {
        if (BuildConfig.DEBUG) {
            String msg = formatMessage(format, args);
            println(DEBUG, tag, msg, null);
            android.util.Log.d(tag, msg);
        }
    }

    public static void d(@Nullable String tag, @Nullable String format, @Nullable Throwable tr, Object... args) {
        if (BuildConfig.DEBUG) {
            String msg = formatMessage(format, args);
            println(DEBUG, tag, msg, tr);
            android.util.Log.d(tag, msg, tr);
        }
    }

    public static void i(@Nullable String tag, @Nullable String msg) {
        println(INFO, tag, msg, null);
        android.util.Log.i(tag, msg);
    }

    public static void i(@Nullable String tag, @Nullable String msg, @Nullable Throwable tr) {
        println(INFO, tag, msg, tr);
        android.util.Log.i(tag, msg, tr);
    }

    public static void i(@Nullable String tag, @NonNull String format, Object... args) {
        String msg = formatMessage(format, args);
        println(INFO, tag, msg, null);
        android.util.Log.i(tag, msg);
    }

    public static void i(@Nullable String tag, @Nullable String format, @Nullable Throwable tr, Object... args) {
        String msg = formatMessage(format, args);
        println(INFO, tag, msg, tr);
        android.util.Log.i(tag, msg, tr);
    }

    public static void w(@Nullable String tag, @Nullable String msg) {
        println(WARN, tag, msg, null);
        android.util.Log.w(tag, msg);
    }

    public static void w(@Nullable String tag, @Nullable String msg, @Nullable Throwable tr) {
        println(WARN, tag, msg, tr);
        android.util.Log.w(tag, msg, tr);
    }

    public static void w(@Nullable String tag, @NonNull String format, Object... args) {
        String msg = formatMessage(format, args);
        println(WARN, tag, msg, null);
        android.util.Log.w(tag, msg);
    }

    public static void w(@Nullable String tag, @Nullable String format, @Nullable Throwable tr, Object... args) {
        String msg = formatMessage(format, args);
        println(WARN, tag, msg, tr);
        android.util.Log.w(tag, msg, tr);
    }

    public static void w(@Nullable String tag, @Nullable Throwable tr) {
        println(WARN, tag, null, tr);
        android.util.Log.w(tag, tr);
    }

    public static void e(@Nullable String tag, @Nullable String msg) {
        println(ERROR, tag, msg, null);
        android.util.Log.e(tag, msg);
    }

    public static void e(@Nullable String tag, @Nullable String msg, @Nullable Throwable tr) {
        println(ERROR, tag, msg, tr);
        android.util.Log.e(tag, msg, tr);
    }

    public static void e(@Nullable String tag, @NonNull String format, Object... args) {
        String msg = formatMessage(format, args);
        println(ERROR, tag, msg, null);
        android.util.Log.e(tag, msg);
    }

    public static void e(@Nullable String tag, @NonNull Throwable e) {
        println(ERROR, tag, null, e);
        android.util.Log.e(tag, null, e);
    }

    public static void e(@Nullable String tag, @Nullable String format, @Nullable Throwable tr, Object... args) {
        String msg = formatMessage(format, args);
        println(ERROR, tag, msg, tr);
        android.util.Log.e(tag, msg, tr);
    }

    @Nullable
    private static String formatMessage(@Nullable String format, @Nullable Object... args) {
        if (format == null || args == null || args.length == 0) {
            return format;
        }
        return String.format(Locale.ROOT, format, args);
    }

    private static void println(@Level int level, @Nullable String tag, @Nullable String msg, @Nullable Throwable tr) {
        if (sInstance == null) return;
        StringBuilder sb = new StringBuilder();
        sb.append(DATE_FORMAT.format(new Date(System.currentTimeMillis()))).append(" ");
        switch (level) {
            case ASSERT:
                sb.append("A/");
                break;
            case DEBUG:
                sb.append("D/");
                break;
            case ERROR:
                sb.append("E/");
                break;
            case INFO:
                sb.append("I/");
                break;
            case VERBOSE:
                sb.append("V/");
                break;
            case WARN:
                sb.append("W/");
                break;
        }
        sb.append(tag == null ? "App Manager" : tag);
        if (msg != null) sb.append(": ").append(msg);
        sInstance.println(sb, tr);
    }
}
