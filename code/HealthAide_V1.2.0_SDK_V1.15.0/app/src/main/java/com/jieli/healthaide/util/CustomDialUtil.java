package com.jieli.healthaide.util;

import android.content.Context;
import android.text.TextUtils;

import androidx.annotation.NonNull;

import com.jieli.healthaide.tool.customdial.model.CustomDialInfo;
import com.jieli.jl_rcsp.util.WatchFileUtil;

import java.io.File;
import java.util.Objects;

/**
 * CustomDialUtil
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/2/6
 * note:  自定义表盘背景工具类
 */
public class CustomDialUtil {

    /**
     * 动态相册文件夹
     */
    public final static String DIR_ALBUM = "album";
    /**
     * 视频表盘文件夹
     */
    public final static String DIR_VIDEO = "video";
    /**
     * 图像文件夹
     */
    public final static String DIR_IMAGE = "image";

    /**
     * 原素材文件夹(动态相册子文件夹)
     */
    /**
     * 原始素材文件夹
     */
    public final static String DIR_SRC = "src";
    /**
     * 裁剪素材文件夹
     */
    public final static String DIR_CROP = "crop";
    /**
     * 临时文件夹
     */
    public final static String DIR_TEMP = "temp";


    public final static String WATCH_PREFIX = "WATCH";

    public final static String CUSTOM_BG_BITMAP_PREFIX = "BGP_W";
    public final static String CUSTOM_BG_GIF_PREFIX = "BGG_W";
    public final static String CUSTOM_BG_VIDEO_PREFIX = "BGV_W";

    public final static String IMAGE_FILE_PREFIX = "image_";
    public final static String CROP_FILE_PREFIX = "crop_";
    public final static String BITMAP_FILE_PREFIX = "IMG_";
    public final static String GIF_FILE_PREFIX = "GIF_";
    public final static String VIDEO_FILE_PREFIX = "VID_";


    public static final String JPG_FORMAT = ".jpg";

    public static final String PNG_FORMAT = ".png";
    public static final String GIF_FORMAT = ".gif";
    public static final String MP4_FORMAT = ".mp4";

    public static final String IMAGE_SUFFIX = PNG_FORMAT;

    public static String formatMac(String mac) {
        if (null == mac) return "";
        return mac.replaceAll(":", "");
    }

    public static String formatSeq(int seq) {
        if (seq < 10) {
            return "00" + seq;
        } else if (seq < 100) {
            return "0" + seq;
        } else {
            return String.valueOf(seq);
        }
    }

    public static String getCustomDialDirName(@CustomDialInfo.ResourceType int resourceType) {
        switch (resourceType) {
            case CustomDialInfo.RESOURCE_TYPE_GIF:
                return DIR_ALBUM;
            case CustomDialInfo.RESOURCE_TYPE_GIF_VIDEO:
            case CustomDialInfo.RESOURCE_TYPE_VIDEO:
                return DIR_VIDEO;
            default:
                return DIR_IMAGE;
        }
    }

    public static String generateCustomFileName(@CustomDialInfo.ResourceType int resourceType, String dialName) {
        String seq = formatSeq(0);
        if (dialName != null && (dialName.startsWith(WATCH_PREFIX)
                || dialName.startsWith(WATCH_PREFIX.toLowerCase()))) {
            int start = WATCH_PREFIX.length();
            int end = dialName.getBytes().length;
            if (end > start) {
                seq = dialName.substring(start, end);
            }
            try {
                seq = formatSeq(Integer.parseInt(seq));
            } catch (Exception ignore) {
            }
        }
        if (resourceType == CustomDialInfo.RESOURCE_TYPE_VIDEO) {
            return CUSTOM_BG_VIDEO_PREFIX + seq;
        } else if (resourceType == CustomDialInfo.RESOURCE_TYPE_GIF || resourceType == CustomDialInfo.RESOURCE_TYPE_GIF_VIDEO) {
            return CUSTOM_BG_GIF_PREFIX + seq;
        }
        return CUSTOM_BG_BITMAP_PREFIX + seq;
    }

    public static String getOutputDirPath(@NonNull Context context, @NonNull String uid, @NonNull String mac, int resourceType) {
        String userDirName = "" + Objects.hash(uid, mac);
        String resDirName = getCustomDialDirName(resourceType);
        String outputDirPath = FileUtil.createFilePath(context, HealthConstant.DIR_CUSTOM_DIAL, userDirName, resDirName);
        if (resourceType == CustomDialInfo.RESOURCE_TYPE_GIF) {
            outputDirPath = generateAlbumDirPath(outputDirPath);
        }
        return outputDirPath;
    }

    public static String getCropFileName(@CustomDialInfo.ResourceType int resourceType, String filePath) {
        if (resourceType == CustomDialInfo.RESOURCE_TYPE_VIDEO || resourceType == CustomDialInfo.RESOURCE_TYPE_GIF_VIDEO ||
                (resourceType == CustomDialInfo.RESOURCE_TYPE_GIF && FileUtil.isGif(filePath))) {
            return CustomDialUtil.CROP_FILE_PREFIX + FormatUtil.formatTime() + FileUtil.getFileSuffix(filePath);
        }
        return CustomDialUtil.CROP_FILE_PREFIX + FormatUtil.formatTime() + CustomDialUtil.IMAGE_SUFFIX;
    }

    private static String generateAlbumDirPath(String dirPath) {
        if (null == dirPath) return null;
        File dirFile = new File(dirPath);
        if (!dirFile.exists() || !dirFile.isDirectory()) return dirPath;
        File[] files = dirFile.listFiles();
        if (null == files || files.length == 0) { // 空文件夹
            File albumDir = new File(dirFile, "1");
            return albumDir.mkdir() ? albumDir.getAbsolutePath() : dirPath;
        }
        int maxFolderValue = 0;
        for (File file : files) {
            String fileName = file.getName();
            if (file.isDirectory() && TextUtils.isDigitsOnly(fileName)) {
                try {
                    int number = Integer.parseInt(fileName);
                    if (maxFolderValue < number) {
                        maxFolderValue = number;
                    }
                } catch (Exception ignore) {
                }
            }
        }
        File albumDir = new File(dirFile, "" + (maxFolderValue + 1));
        return albumDir.mkdir() ? albumDir.getAbsolutePath() : dirPath;
    }

    public static String getCropFilePath(String filePath) {
        if (null == filePath) return null;
        File file = new File(filePath);
        if (!file.exists()) return filePath;
        String dirName;
        if (file.isDirectory()) {
            dirName = file.getName();
            File dirFile;
            if (CustomDialUtil.DIR_CROP.equalsIgnoreCase(dirName)) {
                return filePath;
            } else if (CustomDialUtil.DIR_SRC.equalsIgnoreCase(dirName)) {
                dirFile = new File(file.getParentFile(), CustomDialUtil.DIR_CROP);
            } else {
                dirFile = new File(file, CustomDialUtil.DIR_CROP);
            }
            if (!dirFile.exists()) {
                if (!dirFile.mkdir()) return filePath;
            }
            return dirFile.getPath();
        }
        File parent = file.getParentFile();
        if (null == parent) return filePath;
        dirName = parent.getName();
        if (CustomDialUtil.DIR_CROP.equalsIgnoreCase(dirName)) {
            return filePath;
        }
        File dirFile;
        if (CustomDialUtil.DIR_SRC.equalsIgnoreCase(dirName)) {
            dirFile = new File(parent.getParentFile(), CustomDialUtil.DIR_CROP);
        } else {
            dirFile = new File(parent, CustomDialUtil.DIR_CROP);
        }
        if (!dirFile.exists()) {
            if (!dirFile.mkdir()) return filePath;
        }
        String fileName = file.getName();
        if (!FileUtil.isGif(fileName)) {
            fileName = WatchFileUtil.getNameNoSuffix(fileName) + IMAGE_SUFFIX;
        }
        return dirFile.getAbsolutePath() + File.separator + fileName;
    }

    /**
     * 清楚自定义表盘文件的资源
     *
     * @param dialInfo 自定义表盘信息
     */
    public static void releaseCustomDialInfo(CustomDialInfo dialInfo) {
        if (null == dialInfo) return;
        String binFilePath = dialInfo.getBinFilePath();
        if (!TextUtils.isEmpty(binFilePath)) { //删除二进制文件
            FileUtil.deleteFile(new File(binFilePath));
        }
        dialInfo.setBinFilePath(null).setBinFileCrc((short) 0);
        String displayFilePath = dialInfo.getDisplayFilePath();
        if (!TextUtils.isEmpty(displayFilePath)) { //删除展示文件
            FileUtil.deleteFile(new File(displayFilePath));
        }
        dialInfo.setDisplayFilePath(null).setStartTime(0).setDuration(0);
        boolean isDeleteSrc = false;
        int resourceType = dialInfo.getResourceType();
        String srcFilePath = dialInfo.getSrcFilePath();
        File srcFile = new File(srcFilePath);
        if (resourceType == CustomDialInfo.RESOURCE_TYPE_GIF) {
            if (srcFile.exists() && srcFile.isDirectory()) {
                File parentFile = srcFile.getParentFile();
                FileUtil.deleteFile(parentFile);
                isDeleteSrc = true;
            }
        }
        if (!isDeleteSrc && !TextUtils.isEmpty(srcFilePath)) { //删除源文件
            FileUtil.deleteFile(srcFile);
        }
        dialInfo.setSrcFilePath(null);
    }
}
