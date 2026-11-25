package com.jieli.healthaide.util;

import android.Manifest;
import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.SystemClock;
import android.os.UserManager;
import android.provider.MediaStore;
import android.provider.OpenableColumns;

import androidx.annotation.NonNull;
import androidx.core.content.FileProvider;

import com.jieli.bluetooth_connect.util.ConnectUtil;
import com.jieli.bluetooth_connect.util.JL_Log;
import com.jieli.component.Logcat;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import permissions.dispatcher.PermissionUtils;

/**
 * FileUtil
 *
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 文件工具类
 * @since 2025/7/25
 */
public class FileUtil {

    private static final String TAG = "FileUtil";
    private static final int BUFFER_SIZE = 8192; // 8KB 缓冲区
    public static final String DIR_HEALTH_AIDE = "HealthAide";

    /**
     * 内部业务数据目录，挂在 filesDir 下，避免与模块自己的目录混用
     */
    private static final String DIR_INTERNAL_STORAGE = DIR_HEALTH_AIDE;
    /**
     * 外部目录真实写探测使用的临时目录名
     */
    private static final String DIR_WRITE_PROBE = ".write_probe";
    /**
     * 外部目录探测失败后的缓存时间，避免频繁 IO
     */
    private static final long PROBE_FAIL_TTL_MS = 10_000L;
    private static final String SP_STORAGE = "storage_root_config";
    private static final String KEY_FORCE_INTERNAL = "force_internal";

    private static final Object sRootLock = new Object();
    private static volatile File sStorageRoot;
    private static volatile File sExternalRoot;
    private static volatile File sCacheRoot;
    private static volatile ProbeSnapshot sExternalProbe;
    private static volatile String sLastRootLog;

    public static String getDownloadFilePath(String fileName) {
        return Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).getPath()
                + File.separator + DIR_HEALTH_AIDE + File.separator + fileName;
    }

    /**
     * 判断文件是否Download文件夹
     *
     * @param context  Context 上下文
     * @param fileName String 文件名
     * @return Boolean 结果
     */
    public static boolean isFileInDownload(@NonNull Context context, @NonNull String fileName) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && !PermissionUtils.hasSelfPermissions(context, Manifest.permission.READ_EXTERNAL_STORAGE)) {
            return false;
        }
        String selection = MediaStore.Downloads.DISPLAY_NAME + " = ?";
        String[] args = new String[]{fileName};
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                Cursor cursor = context.getContentResolver().query(
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        null,
                        selection,
                        args,
                        null
                );
                if (null == cursor) return false;
                boolean result = false;
                while (cursor.moveToFirst()) {
                    String name = cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME));
                    result = fileName.equals(name);
                    if (result) break;
                }
                cursor.close();
                if (result) return true;
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        try {
            return new File(getDownloadFilePath(fileName)).exists();
        } catch (Exception e) {
            e.printStackTrace();
        }
        return false;
    }

    public static String formatFileSize(long fileSize) {
        if (fileSize < 1024) {
            return "$fileSize Bytes";
        }
        float value = fileSize / 1024f;
        if (value < 1024) {
            return ConnectUtil.formatString("%.1f KB", value);
        }
        value /= 1024f;
        if (value < 1024) {
            return ConnectUtil.formatString("%.1f MB", value);
        }
        value /= 1024f;
        return ConnectUtil.formatString("%.1f GB", value);
    }

    public static Uri getUriByPath(@NonNull Context context, String path) {
        if (null == path || path.isEmpty()) return null;
        return getUriByFile(context, new File(path));
    }


    public static Uri getUriByFile(@NonNull Context context, File file) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            return FileProvider.getUriForFile(context, context.getPackageName() + ".fileprovider", file);
        } else {
            return Uri.fromFile(file);
        }
    }

    public static boolean deleteFile(File file) {
        if (null == file || !file.exists()) return false;
        if (file.isFile()) {
            return file.delete();
        }
        File[] childFiles = file.listFiles();
        if (null == childFiles) {
            //空文件夹，直接删除
            return file.delete();
        }
        for (File child : childFiles) {
            if (!deleteFile(child)) {
                //删除文件失败
                return false;
            }
        }
        //已删除子文件，空文件夹，删除
        return file.delete();
    }

    /**
     * 通过Uri获取文件名称
     *
     * @param context Context 上下文
     * @param uri     Uri 文件路径
     * @return String 文件名
     */
    public static String getFileNameByUri(Context context, Uri uri) {
        if (null == context || null == uri) return null;
        if ("content".equalsIgnoreCase(uri.getScheme())) {
            final ContentResolver resolver = context.getContentResolver();
            if (null == resolver) return null;
            try (Cursor cursor = resolver.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (null == cursor) return null;
                if (cursor.moveToFirst()) {
                    return cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME));
                }
            } catch (Exception ignore) {
            }
            return null;
        }
        return uri.getLastPathSegment();
    }

    /**
     * 获取应用业务数据根目录
     * <p>优先外部私有目录；外部存储不可用或不可写时回退内部 filesDir/HealthAide。</p>
     *
     * @param context Context 上下文
     * @return File 根目录
     */
    public static File getStorageRoot(Context context) {
        if (context == null) return null;
        Context appContext = getApplicationContext(context);
        File root = sStorageRoot;
        if (root != null && root.isDirectory()) return root;
        synchronized (sRootLock) {
            root = sStorageRoot;
            if (root != null && root.isDirectory()) return root;
            if (isForceInternal(appContext)) {
                File internalRoot = getInternalStorageRoot(appContext);
                sStorageRoot = internalRoot;
                logRootChange("persisted-internal", internalRoot);
                return internalRoot;
            }
            File externalRoot = getExternalStorageRoot(appContext);
            if (externalRoot != null) {
                sStorageRoot = externalRoot;
                logRootChange("external", externalRoot);
                return externalRoot;
            }
            if (shouldPersistInternal(appContext)) {
                setForceInternal(appContext);
            }
            File internalRoot = getInternalStorageRoot(appContext);
            sStorageRoot = internalRoot;
            logRootChange("fallback-internal", internalRoot);
            return internalRoot;
        }
    }

    /**
     * 获取缓存根目录
     * <p>优先外部缓存目录；不可用时回退内部 cacheDir。</p>
     *
     * @param context Context 上下文
     * @return File 缓存根目录
     */
    public static File getCacheRoot(Context context) {
        if (context == null) return null;
        Context appContext = getApplicationContext(context);
        File root = sCacheRoot;
        if (root != null && root.isDirectory()) return root;
        synchronized (sRootLock) {
            root = sCacheRoot;
            if (root != null && root.isDirectory()) return root;
            File external = appContext.getExternalCacheDir();
            if (external != null && isWritableRoot(external)) {
                sCacheRoot = external;
                return external;
            }
            File internal = appContext.getCacheDir();
            if (internal != null && !internal.isDirectory()) {
                internal.mkdirs();
            }
            sCacheRoot = internal;
            return internal;
        }
    }

    /**
     * 外部私有文件目录是否可用
     *
     * @param context Context 上下文
     * @return boolean 结果
     */
    public static boolean isExternalStorageAvailable(Context context) {
        if (context == null) return false;
        return getExternalStorageRoot(getApplicationContext(context)) != null;
    }

    private static Context getApplicationContext(Context context) {
        Context appContext = context.getApplicationContext();
        return appContext != null ? appContext : context;
    }

    private static File getExternalStorageRoot(Context context) {
        File cached = sExternalRoot;
        if (cached != null && cached.isDirectory()) return cached;
        sExternalRoot = null;
        if (!isExternalVolumeReady() || isUserLocked(context)) return null;
        File root = context.getExternalFilesDir(null);
        if (root == null || !isWritableRoot(root)) return null;
        sExternalRoot = root;
        return root;
    }

    private static File getInternalStorageRoot(Context context) {
        File filesDir = context.getFilesDir();
        if (filesDir == null) return null;
        File root = new File(filesDir, DIR_INTERNAL_STORAGE);
        if (!root.isDirectory()) {
            root.mkdirs();
        }
        return root;
    }

    private static boolean isWritableRoot(File dir) {
        if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) return false;
        String path = dir.getAbsolutePath();
        ProbeSnapshot snapshot = sExternalProbe;
        if (isProbeFresh(snapshot, path)) return snapshot.writable;
        synchronized (sRootLock) {
            snapshot = sExternalProbe;
            if (isProbeFresh(snapshot, path)) return snapshot.writable;
            boolean writable = probeWritable(dir);
            sExternalProbe = new ProbeSnapshot(path, writable, SystemClock.elapsedRealtime());
            return writable;
        }
    }

    private static boolean isProbeFresh(ProbeSnapshot snapshot, String path) {
        return snapshot != null && snapshot.path.equals(path)
                && (snapshot.writable
                || SystemClock.elapsedRealtime() - snapshot.time < PROBE_FAIL_TTL_MS);
    }

    private static boolean probeWritable(File dir) {
        File probe = new File(dir, DIR_WRITE_PROBE);
        try {
            if (probe.exists() && !probe.delete()) return false;
            boolean created = probe.mkdir() || probe.isDirectory();
            if (created) probe.delete();
            return created;
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean isExternalVolumeReady() {
        return Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState())
                || Environment.getExternalStorageDirectory().isDirectory();
    }

    private static boolean isUserLocked(Context context) {
        try {
            UserManager userManager = (UserManager) context.getSystemService(Context.USER_SERVICE);
            return userManager != null && !userManager.isUserUnlocked();
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean shouldPersistInternal(Context context) {
        try {
            if (!isExternalVolumeReady() || isUserLocked(context)) return false;
            File oldExternalDir = new File(Environment.getExternalStorageDirectory(),
                    "Android/data/" + context.getPackageName());
            return !oldExternalDir.exists();
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean isForceInternal(Context context) {
        return context.getSharedPreferences(SP_STORAGE, Context.MODE_PRIVATE)
                .getBoolean(KEY_FORCE_INTERNAL, false);
    }

    private static void setForceInternal(Context context) {
        context.getSharedPreferences(SP_STORAGE, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_FORCE_INTERNAL, true).commit();
    }

    private static void logRootChange(String reason, File root) {
        String path = root == null ? "null" : root.getAbsolutePath();
        if (path.equals(sLastRootLog)) return;
        sLastRootLog = path;
        if ("external".equals(reason)) {
            Logcat.i(TAG, "storage root: " + reason + ", path = " + path);
        } else {
            Logcat.w(TAG, "storage root: " + reason + ", path = " + path);
        }
    }

    public static String createFilePath(Context context, String... dirNames) {
        if (context == null || dirNames == null || dirNames.length == 0) return null;
        File file = getStorageRoot(context);
        if (file == null) return null;
        StringBuilder filePath = new StringBuilder(file.getPath());
        if (filePath.toString().endsWith("/")) {
            filePath = new StringBuilder(filePath.substring(0, filePath.lastIndexOf("/")));
        }
        for (String dirName : dirNames) {
            filePath.append("/").append(dirName);
            file = new File(filePath.toString());
            if (!file.isDirectory() && !file.mkdirs() && !file.isDirectory()) {
                Logcat.w(TAG, "create dir failed. filePath = " + filePath);
                break;
            }
        }
        return filePath.toString();
    }


    public static String getFileNameByPath(String filePath) {
        if (null == filePath || filePath.isEmpty()) return "";
        int index = filePath.lastIndexOf(File.separator);
        if (index == -1) {
            return filePath;
        }
        if (index + 1 == filePath.length()) {
            return "";
        }
        return filePath.substring(index + 1);
    }

    public static String getFileSuffix(String fileName) {
        if (null == fileName) return null;
        int index = fileName.lastIndexOf(".");
        if (index != -1) {
            return fileName.substring(index);
        }
        return fileName;
    }

    /**
     * 判断文件是否GIF文件
     *
     * @param fileName String 文件名
     * @return boolean 结果码
     */
    public static boolean isGif(String fileName) {
        if (null == fileName || fileName.isEmpty()) return false;
        return fileName.endsWith(".gif") || fileName.endsWith(".GIF");
    }


    public static int getFileCount(String filePath) {
        if (null == filePath) return 0;
        File file = new File(filePath);
        if (!file.exists()) return 0;
        if (!file.isDirectory()) return 1;
        File[] files = file.listFiles();
        if (null == files) return 0;
        int count = 0;
        for (File file1 : files) {
            if (file1.isFile()) {
                count++;
            }
        }
        return count;
    }

    /**
     * 复制文件
     *
     * @param srcPath  源文件路径
     * @param destPath 目标文件路径
     * @return true 成功，false 失败
     */
    public static boolean copyFile(String srcPath, String destPath) {
        File file = new File(srcPath);
        if (!file.exists()) {
            return false;
        }
        try {
            final OutputStream outputStream = new FileOutputStream(destPath);
            FileInputStream input = new FileInputStream(file);
            byte[] buffer = new byte[1024];
            int readSize;
            while ((readSize = input.read(buffer)) != -1) {
                outputStream.write(buffer, 0, readSize);
            }
            outputStream.close();
            input.close();
            return true;
        } catch (IOException ignore) {

        }
        return false;
    }

    /**
     * 对比两个文件的内容是否完全相同
     *
     * @param file1 第一个文件
     * @param file2 第二个文件
     * @return true 如果内容相同，false 如果不同或文件不存在
     */
    public static boolean compare(File file1, File file2) {
        // 1. 基础非空检查
        if (file1 == null || file2 == null) {
            JL_Log.w(TAG, "compare", "One of the paths is null.");
            return false;
        }

        // 2. 存在性检查
        if (!file1.exists() || !file2.exists()) {
            JL_Log.w(TAG, "compare", "One of the paths does not exist: " +
                    (file1.exists() ? file2.getAbsolutePath() : file1.getAbsolutePath()));
            return false;
        }

        // 3. 类型一致性检查 (一个文件 vs 一个文件夹)
        boolean isDir1 = file1.isDirectory();
        boolean isDir2 = file2.isDirectory();

        if (isDir1 != isDir2) {
            JL_Log.w(TAG, "compare", "Type mismatch: One is a file, the other is a directory.");
            return false;
        }

        // 4. 分发逻辑
        if (isDir1) {
            // 都是文件夹
            return compareDirectories(file1, file2);
        } else {
            // 都是文件
            return compareFiles(file1, file2);
        }
    }

    /**
     * 对比两个文件的内容
     */
    private static boolean compareFiles(File file1, File file2) {
        // 长度预检 (最快优化)
        if (file1.length() != file2.length()) {
            return false;
        }

        // 空文件处理
        if (file1.length() == 0L) {
            return true;
        }

        String hash1 = getFileHash(file1);
        String hash2 = getFileHash(file2);

        if (hash1 == null || hash2 == null) {
            JL_Log.e(TAG, "compareFiles", "Hash calculation failed for files.");
            return false;
        }

        return hash1.equals(hash2);
    }

    /**
     * 对比两个文件夹的结构和内容
     */
    private static boolean compareDirectories(File dir1, File dir2) {
        Map<String, File> map1 = getAllFilesRelative(dir1, dir1);
        Map<String, File> map2 = getAllFilesRelative(dir2, dir2);

        // 1. 数量检查
        if (map1.size() != map2.size()) {
            return false;
        }

        // 2. 路径集合检查
        Set<String> keys1 = map1.keySet();
        Set<String> keys2 = map2.keySet();
        if (!keys1.equals(keys2)) {
            return false;
        }

        // 3. 逐个文件内容检查
        for (String key : keys1) {
            File f1 = map1.get(key);
            File f2 = map2.get(key);
            if (f1 == null || f2 == null) {
                return false;
            }
            // 再次长度预检
            if (f1.length() != f2.length()) {
                return false;
            }

            // 递归调用文件对比 (这里直接调 compareFiles 效率更高，虽然调用 compare 也可以)
            if (!compareFiles(f1, f2)) {
                JL_Log.d(TAG, "compareDirectories", "Content mismatch found in: " + key);
                return false;
            }
        }

        return true;
    }

    /**
     * 计算文件 SHA-256 哈希
     */
    private static String getFileHash(File file) {
        try (FileInputStream fis = new FileInputStream(file)) {
            return calculateStreamHash(fis);
        } catch (IOException e) {
            JL_Log.e(TAG, "getFileHash", "IO Error reading file: " + file.getName() + ", " + e.getMessage());
            return null;
        }
    }

    /**
     * 通用流哈希计算 (支持 FileInputStream 或 ContentResolver InputStream)
     */
    public static String calculateStreamHash(InputStream inputStream) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[BUFFER_SIZE];
            int bytesRead;

            while ((bytesRead = inputStream.read(buffer)) != -1) {
                digest.update(buffer, 0, bytesRead);
            }

            return bytesToHex(digest.digest());
        } catch (NoSuchAlgorithmException | IOException e) {
            JL_Log.e(TAG, "calculateStreamHash", "Error calculating hash. " + e.getMessage());
            return null;
        }
    }

    /**
     * 复制文件夹
     *
     * @param srcPath  源文件件
     * @param destPath 目标文件夹
     * @return 操作结果
     */
    public static boolean copyFolder(String srcPath, String destPath) {
        if (null == srcPath || null == destPath) return false;
        File srcFile = new File(srcPath);
        if (!srcFile.exists() || !srcFile.isDirectory()) return false;
        File destFile = new File(destPath);
        if (destFile.exists()) {
            if (!deleteFile(destFile)) { //删除目标目录失败
                return false;
            }
            if (!destFile.mkdir()) {
                return false;
            }
        }
        File[] files = srcFile.listFiles();
        if (null == files) { //空文件夹
            return true;
        }
        for (File file : files) {
            File copyFile = new File(destPath, file.getName());
            boolean ret;
            if (file.isDirectory()) {
                ret = copyFolder(file.getPath(), copyFile.getPath());
            } else {
                ret = copyFile(file.getPath(), copyFile.getPath());
            }
            if (!ret) {
                deleteFile(copyFile);
                return false;
            }
        }
        return true;
    }

    /**
     * 交换文件/文件夹
     *
     * @param filePath1 文件1路径
     * @param filePath2 文件2路径
     * @return 操作结果
     */
    public static boolean swapFiles(String filePath1, String filePath2) {
        if (null == filePath1 || null == filePath2) return false;
        File file1 = new File(filePath1);
        if (!file1.exists()) return false;
        File file2 = new File(filePath2);
        if (file1.isFile()) {
            return swapFileContents(file1, file2);
        }
        return swapFolderContents(file1, file2);
    }

    /**
     * 交换文件
     *
     * @param file1 文件1
     * @param file2 文件2
     * @return 操作结果
     */
    public static boolean swapFileContents(@NonNull File file1, @NonNull File file2) {
        String filePath1 = file1.getPath();
        String filePath2 = file2.getPath();
        if (!file1.exists() || !file1.isFile()) {
            //无效对象
            return false;
        }
        if (!file2.exists()) {
            return copyFile(filePath1, filePath2);
        }
        if (!file2.isFile()) {
            //无效对象
            return false;
        }
        if (filePath1.equals(filePath2)) {
            return true;
        }
        int index = filePath1.lastIndexOf(".");
        String tempFilePath = index == -1 ? filePath1 + ".temp"
                : filePath1.substring(0, index) + ".temp";
        File tempFile = new File(tempFilePath);
        boolean ret;
        // 第一步, 复制file1到tempFile
        ret = copyFile(filePath1, tempFilePath);
        if (ret) {
            //第二步，复制file2到file1
            ret = copyFile(filePath2, filePath1);
        }
        if (ret) {
            //第三步，复制tempFile到file2
            ret = copyFile(tempFilePath, filePath2);
        }
        deleteFile(tempFile);
        return ret;
    }

    /**
     * 交换文件夹
     *
     * @param folder1 文件夹1
     * @param folder2 文件夹2
     * @return 操作结果
     */
    public static boolean swapFolderContents(@NonNull File folder1, @NonNull File folder2) {
        String folder1Path = folder1.getPath();
        String folder2Path = folder2.getPath();
        if (!folder1.exists() || !folder1.isDirectory()) {
            //无效对象
            return false;
        }
        if (!folder2.exists()) {
            return copyFolder(folder1Path, folder2Path);
        }
        if (!folder2.isDirectory()) {
            //无效对象
            return false;
        }
        if (folder1Path.equals(folder2Path)) { // 同一个文件夹，无需交换
            return true;
        }
        // 确保两个文件夹在同一父目录下创建临时目录（保证同文件系统）
        File parent = folder1.getParentFile();
        if (parent == null) parent = folder1.getAbsoluteFile().getParentFile();
        if (null == parent) {
            return false;
        }
        File tempDir = new File(parent, "temp");
        if (tempDir.exists()) {
            deleteFile(tempDir);
        }
        if (!tempDir.mkdir()) {
            return false;
        }
        String tempDirPath = tempDir.getPath();
        boolean ret;
        // 第一步, 复制folder1Path到tempDirPath
        ret = copyFolder(folder1Path, tempDirPath);
        if (ret) {
            // 第二步，复制folder2Path到folder1Path
            ret = copyFolder(folder2Path, folder1Path);
        }
        if (ret) {
            // 第三步，复制tempDirPath到folder2Path
            ret = copyFolder(tempDirPath, folder2Path);
        }
        deleteFile(tempDir);
        return ret;
    }

    /**
     * 字节转十六进制
     */
    private static String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    /**
     * 递归获取目录下所有文件的相对路径映射
     */
    private static Map<String, File> getAllFilesRelative(File currentDir, File rootDir) {
        Map<String, File> result = new HashMap<>();
        File[] files = currentDir.listFiles();

        if (files == null) {
            return result;
        }

        String rootPath = rootDir.getAbsolutePath();
        if (!rootPath.endsWith(File.separator)) {
            rootPath += File.separator;
        }

        for (File file : files) {
            if (file.isDirectory()) {
                result.putAll(getAllFilesRelative(file, rootDir));
            } else {
                String absolutePath = file.getAbsolutePath();
                if (absolutePath.startsWith(rootPath)) {
                    String relativePath = absolutePath.substring(rootPath.length());
                    result.put(relativePath, file);
                }
            }
        }
        return result;
    }

    private static class ProbeSnapshot {
        private final String path;
        private final boolean writable;
        private final long time;

        private ProbeSnapshot(String path, boolean writable, long time) {
            this.path = path;
            this.writable = writable;
            this.time = time;
        }
    }
}
