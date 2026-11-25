package com.jieli.watchtesttool.ui.function.file.small.cache;

import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.watchtesttool.WatchApplication;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 小文件内容本地缓存
 * @since 2026/10/26
 */
public class SmallFileCache {
    private static final String TAG = SmallFileCache.class.getSimpleName();
    private static final String DIR_NAME = "small_file";
    private static final String FILE_SUFFIX = ".bin";
    private static final long MAX_FILE_SIZE = 1024 * 1024;

    /**
     * 判断小文件是否已下载
     *
     * @param type 文件类型
     * @param id   文件ID
     * @param size 文件大小
     * @return 是否已下载
     */
    public static boolean isDownloaded(byte type, short id, int size) {
        if (size <= 0) return false;
        File file = getCacheFile(type, id);
        return file.isFile() && file.length() == size;
    }

    /**
     * 读取本地缓存的小文件内容
     *
     * @param type 文件类型
     * @param id   文件ID
     * @return 文件内容，未下载返回 null
     */
    public static byte[] read(byte type, short id) {
        File file = getCacheFile(type, id);
        if (!file.isFile()) return null;
        long length = file.length();
        if (length <= 0 || length > MAX_FILE_SIZE) return null;
        byte[] data = new byte[(int) length];
        try (FileInputStream input = new FileInputStream(file)) {
            int offset = 0;
            while (offset < data.length) {
                int count = input.read(data, offset, data.length - offset);
                if (count < 0) break;
                offset += count;
            }
            return offset == data.length ? data : null;
        } catch (IOException e) {
            JL_Log.e(TAG, "read", "read small file cache failed : " + e.getMessage());
            return null;
        }
    }

    /**
     * 保存小文件内容到本地缓存
     *
     * @param type 文件类型
     * @param id   文件ID
     * @param data 文件内容
     * @return 是否保存成功
     */
    public static boolean write(byte type, short id, byte[] data) {
        if (null == data || data.length == 0) return false;
        File file = getCacheFile(type, id);
        File parent = file.getParentFile();
        if (null != parent && !parent.exists() && !parent.mkdirs()) {
            return false;
        }
        try (FileOutputStream output = new FileOutputStream(file)) {
            output.write(data);
            output.flush();
            return true;
        } catch (IOException e) {
            JL_Log.e(TAG, "write", "write small file cache failed : " + e.getMessage());
            return false;
        }
    }

    /**
     * 删除小文件本地缓存
     *
     * @param type 文件类型
     * @param id   文件ID
     */
    public static void delete(byte type, short id) {
        File file = getCacheFile(type, id);
        if (file.exists() && !file.delete()) {
            JL_Log.w(TAG, "delete", "delete small file cache failed : " + file.getPath());
        }
    }

    private static File getCacheFile(byte type, short id) {
        File dir = new File(WatchApplication.getWatchApplication().getFilesDir(), DIR_NAME);
        return new File(dir, (type & 0xFF) + "_" + id + FILE_SUFFIX);
    }
}
