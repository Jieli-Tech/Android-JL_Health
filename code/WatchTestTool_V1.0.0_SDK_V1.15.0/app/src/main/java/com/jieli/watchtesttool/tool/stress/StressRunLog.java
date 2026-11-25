package com.jieli.watchtesttool.tool.stress;

import androidx.annotation.NonNull;

import com.jieli.watchtesttool.util.WLog;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 压测运行日志，实时落盘避免长时间压测占用内存
 * @since 2026/10/21
 */
public class StressRunLog {

    private static final String tag = "StressRunLog";
    private static final SimpleDateFormat TIME_FORMAT = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US);
    private static final SimpleDateFormat FILE_NAME_FORMAT = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US);

    private final Object lock = new Object();
    private final File logFile;
    private BufferedWriter writer;

    public StressRunLog(@NonNull File dir) {
        if (!dir.exists()) {
            dir.mkdirs();
        }
        logFile = new File(dir, "stress_run_" + FILE_NAME_FORMAT.format(new Date()) + ".log");
        try {
            writer = new BufferedWriter(new FileWriter(logFile, true));
        } catch (IOException e) {
            WLog.e(tag, "StressRunLog", "create log file failed : " + e.getMessage());
        }
    }

    public File getLogFile() {
        return logFile;
    }

    public void write(String msg) {
        if (null == msg) return;
        String line = TIME_FORMAT.format(new Date()) + "  " + msg;
        synchronized (lock) {
            if (null == writer) return;
            try {
                writer.write(line);
                writer.newLine();
                writer.flush();
            } catch (IOException e) {
                WLog.e(tag, "write", "write log failed : " + e.getMessage());
            }
        }
    }

    public void close() {
        synchronized (lock) {
            if (null == writer) return;
            try {
                writer.flush();
                writer.close();
            } catch (IOException e) {
                WLog.e(tag, "close", "close log failed : " + e.getMessage());
            } finally {
                writer = null;
            }
        }
    }

    public void delete() {
        close();
        if (logFile.exists() && !logFile.delete()) {
            WLog.w(tag, "delete", "delete log file failed : " + logFile);
        }
    }
}
