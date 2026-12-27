package cn.sinjet.hudbridge;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

final class BridgeLog {
    private static final String TAG = "SinjetHudBridge";
    private static final long MAX_BYTES = 512L * 1024L;

    private BridgeLog() {}

    static synchronized void i(Context context, String message) {
        Log.i(TAG, message);
        append(context, "I", message, null);
    }

    static synchronized void e(Context context, String message, Throwable error) {
        Log.e(TAG, message, error);
        append(context, "E", message, error);
    }

    static File file(Context context) {
        File dir = context.getExternalFilesDir(null);
        if (dir == null) dir = context.getFilesDir();
        return new File(dir, "hud-bridge.log");
    }

    private static void append(Context context, String level, String message, Throwable error) {
        try {
            File file = file(context);
            String time = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(new Date());
            String line = time + " " + level + " " + message;
            if (error != null) line += " | " + error;
            line += "\n";
            byte[] bytes = line.getBytes(StandardCharsets.UTF_8);
            if (file.length() + bytes.length > MAX_BYTES) {
                File old = new File(file.getParentFile(), "hud-bridge.old.log");
                if (old.exists() && !old.delete()) {
                    Log.w(TAG, "Cannot delete old bridge log");
                }
                if (!file.renameTo(old)) {
                    try (FileOutputStream ignored = new FileOutputStream(file, false)) {
                        // Truncate as a fail-safe so a failed rename cannot grow forever.
                    }
                }
            }
            try (FileOutputStream out = new FileOutputStream(file, true)) {
                out.write(bytes);
            }
        } catch (Exception ignored) {
            Log.w(TAG, "Cannot append log", ignored);
        }
    }
}
