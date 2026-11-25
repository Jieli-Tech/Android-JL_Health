package com.jieli.healthaide.util;

/**
 * 健康APP常量
 *
 * @author zqjasonZhong
 * @since 2021/3/8
 */
public class HealthConstant {

    /// 请求码
    public static final int REQUEST_CODE_PERMISSIONS = 2333;
    public static final int REQUEST_CODE_CHECK_GPS = 2334;
    public static final int REQUEST_CODE_CAMERA = 2335;
    public static final int REQUEST_CODE_STORAGE = 2336;


    /// 文件夹名称
    //升级文件文件夹
    public static final String DIR_UPDATE = "upgrade";
    //表盘文件夹
    public static final String DIR_WATCH = "watch";
    //用户信息文件夹
    public static final String DIR_USER = "user";
    //NFC信息文件夹
    public static final String DIR_NFC = "nfc";
    //日志文件夹
    public static final String DIR_LOG = "log";
    //网络升级文件文件夹
    public static final String DIR_NETWORK = "network";
    //自定义表盘文件夹
    public static final String DIR_CUSTOM_DIAL = "dial";

    /// 表盘类型

    public static final int DIAL_TYPE_FREE = 0;
    public static final int DIAL_TYPE_PAY = 1;
    public static final int DIAL_TYPE_RECORD = 2;

    /// 应用包名
    //AOSP 及小米、OPPO、vivo、EMUI 等 ROM 的短信应用
    public final static String PACKAGE_NAME_SYS_MESSAGE = "com.android.mms";
    //Pixel、Google 原生系统及多数海外机型的短信应用(Google 信息)
    public final static String PACKAGE_NAME_GOOGLE_MESSAGE = "com.google.android.apps.messaging";
    //鸿蒙系统的短信应用
    public final static String PACKAGE_NAME_HARMONY_MESSAGE = "com.ohos.mms";
    //华为鸿蒙系统的短信应用
    public final static String PACKAGE_NAME_HUAWEI_HARMONY_MESSAGE = "com.huawei.hmos.mms";
    public final static String PACKAGE_NAME_WECHAT = "com.tencent.mm";
    public final static String PACKAGE_NAME_QQ = "com.tencent.mobileqq";
    public final static String PACKAGE_NAME_DING_DING = "com.alibaba.android.rimet";

    /// 短信应用包名集合
    //短信应用包名随 ROM 不同，短信开关和通知过滤都必须按集合判断，只认 com.android.mms 会导致 Pixel 等机型收不到短信
    public final static String[] PACKAGE_NAME_SMS_ARRAY = new String[]{
            PACKAGE_NAME_SYS_MESSAGE,
            PACKAGE_NAME_GOOGLE_MESSAGE,
            PACKAGE_NAME_HARMONY_MESSAGE,
            PACKAGE_NAME_HUAWEI_HARMONY_MESSAGE,
    };

    /// 数据缓存Key

    public static final String KEY_WEATHER_PUSH = "key_weather_push";

    public static final String KEY_ASSERT_RES_SYNC = "key_assert_res_sync";//更新assert资源文件
    //是否同意隐私协议
    public static final String KEY_AGREE_PRIVACY_POLICY = "key_agree_privacy_policy";


    ///  广播行为

    public static final String ACTION_PAYMENT_SUCCESS = "com.jieli.healthaide.dial_payment_success";
    public static final String ACTION_RECONNECT_DEVICE = "com.jieli.healthaide.reconnect_device";
    public static final String ACTION_UPDATE_RESOURCE_SUCCESS = "com.jieli.healthaide.update_resource_success";

    public static final String EXTRA_WATCH_INFO = "watch_info";

    public static final String KEY_DEVICE_ADDRESS = "key_device_address";

    /// 自定义表盘背景
    public static final String KEY_CUSTOM_DIAL_INFO = "custom_dial_info";

    /// 通用KEY

    public static final String KEY_RESOURCE_URI = "resource_uri";
    public static final String KEY_OUTPUT_PATH = "output_path";

    public static final String KEY_TARGET_WIDTH = "target_width";

    public final static String KEY_TARGET_HEIGHT = "target_height";

    public final static String KEY_IS_CIRCULAR = "is_circular";

    public final static String KEY_RADIUS = "radius";

    public final static String KEY_DURATION = "video_duration";
    public final static String KEY_FRAME_RATE = "frame_rate";

    public final static String KEY_START_TIME = "start_time";
    public final static String KEY_END_TIME = "end_time";

    public final static String KEY_DEVICE_FREE_SIZE = "device_free_size";


}
