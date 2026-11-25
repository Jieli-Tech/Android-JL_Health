package com.jieli.watchtesttool.ui.test;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 设备功能项
 * @since 2026/10/20
 */
public class DeviceFunction {
    public final static int FUNC_FILE_TRANSFER = 1;
    public final static int FUNC_MUSIC_TRANSFER = 2;
    public final static int FUNC_CONTACTS = 3;
    public final static int FUNC_FILE_BROWSE = 4;
    public final static int FUNC_INSERT_WATCH = 5;
    public final static int FUNC_INSERT_WATCH_BG = 6;
    public final static int FUNC_WATCH_BROWSE = 7;
    public final static int FUNC_RANDOM_TEST = 8;
    public final static int FUNC_SMALL_FILE_TRANSFER = 9;
    public final static int FUNC_UPGRADE = 10;
    public final static int FUNC_NETWORK_UPDATE = 11;
    public final static int FUNC_WEATHER_SYNC = 12;
    public final static int FUNC_MESSAGE_SYNC = 13;
    public final static int FUNC_RECORD_TEST = 14;
    public final static int FUNC_STREAMING_CTRL = 15;
    public final static int FUNC_PUSH_STREAMING = 16;
    public final static int FUNC_NAVIGATION_AMAP = 17;
    public final static int FUNC_NAVIGATION_BAIDU = 18;

    private final int id;
    private final String name;

    public DeviceFunction(int id, String name) {
        this.id = id;
        this.name = name;
    }

    public int getId() {
        return id;
    }

    public String getName() {
        return name;
    }
}
