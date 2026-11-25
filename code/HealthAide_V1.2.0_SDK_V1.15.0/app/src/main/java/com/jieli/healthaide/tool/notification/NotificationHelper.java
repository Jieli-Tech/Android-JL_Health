package com.jieli.healthaide.tool.notification;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.widget.RemoteViews;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.jieli.healthaide.tool.watch.WatchManager;
import com.jieli.healthaide.util.CalendarUtil;
import com.jieli.healthaide.util.FormatUtil;
import com.jieli.healthaide.util.HealthConstant;
import com.jieli.jl_rcsp.model.NotificationMsg;
import com.jieli.jl_rcsp.util.JL_Log;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 通知栏处理类
 * @since 2021/4/28
 */
public class NotificationHelper {
    private static final String TAG = NotificationHelper.class.getSimpleName();
    private static final String PACKAGE_NAME = "com_jieli_healthaidl_";
    private static final String CHANNEL = "channel_";
    private static final String ACTION = "action_";
    private static final String NOTIFICATION_CHANNEL_ID_ONE = PACKAGE_NAME + CHANNEL + "001";
    private static final String NOTIFICATION_CHANNEL_ONE_NAME = "Foreground Service Notification";


    public static final String ACTION_NOTIFY_MESSAGE = PACKAGE_NAME + ACTION + "notify_message";
    public static final String ACTION_NOTIFICATION_LISTENER_SETTINGS = "android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS";

    public static final String EXTRA_NOTIFICATION_MSG = "notification_msg";
    public static final String EXTRA_NOTIFICATION_ICON = "notification_icon";

    private static final String ENABLED_NOTIFICATION_LISTENERS = "enabled_notification_listeners";

    /**
     * 通知文本中的不可见控制符（零宽字符、RTL 方向隔离符等），部分设备字库不支持，需要剔除
     */
    private static final Pattern INVISIBLE_CHAR_PATTERN = Pattern.compile("[\u200B-\u200F\u202A-\u202E\u2060-\u2064\u2066-\u2069\uFEFF]");

    /**
     * 最近消息指纹缓存的最大数量，用于过滤通知栏重复上报
     */
    private static final int MAX_RECENT_MESSAGE_COUNT = 200;

    private volatile static NotificationHelper instance;
    private final AppInfoManager mAppInfoManager = AppInfoManager.getInstance();
    private final Handler mUIHandler = new Handler(Looper.getMainLooper());
    private final WatchManager mWatchManager = WatchManager.getInstance();
    private final Map<String, Boolean> mRecentMessageMap = new LinkedHashMap<>();
//    private Thread readAppListThread;
//    private List<AppInfo> mAppInfoList;
//    private OnReadAppListListener mOnReadAppListListener;

    //短信应用由 isSmsPackage() 单独判断（包名随 ROM 不同），这里只列固定开关的应用
    private final String[] defaultAppPackageNameArray = new String[]{
            HealthConstant.PACKAGE_NAME_WECHAT,
            HealthConstant.PACKAGE_NAME_QQ,
            HealthConstant.PACKAGE_NAME_DING_DING
    };

    /**
     * Is Notification Service Enabled.
     * Verifies if the notification listener service is enabled.
     * Got it from: https://github.com/kpbird/NotificationListenerService-Example/blob/master/NLSExample/src/main/java/com/kpbird/nlsexample/NLService.java
     *
     * @return True if enabled, false otherwise.
     */
    public static boolean isNotificationServiceEnabled(Context context) {
        if (null == context) return false;
        String pkgName = context.getPackageName();
        final String flat = Settings.Secure.getString(context.getContentResolver(), ENABLED_NOTIFICATION_LISTENERS);
        if (!TextUtils.isEmpty(flat)) {
            final String[] names = flat.split(":");
            for (String name : names) {
                final ComponentName cn = ComponentName.unflattenFromString(name);
                if (cn != null && TextUtils.equals(pkgName, cn.getPackageName())) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 判断应用是否具有通知权限
     *
     * @param context 上下文
     * @return 寄过
     */
    public static boolean isNotificationEnable(Context context) {
        NotificationManagerCompat notificationManagerCompat = NotificationManagerCompat.from(context);
        return notificationManagerCompat.areNotificationsEnabled();
    }

    public static Notification createNotification(Context context, String title, String content, int smallIconRes, PendingIntent intent) {
        return createNotification(context, title, content, smallIconRes, intent, null);
    }

    public static Notification createNotification(Context context, String title, String content, int smallIconRes, PendingIntent intent, RemoteViews remoteViews) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(NOTIFICATION_CHANNEL_ID_ONE, NOTIFICATION_CHANNEL_ONE_NAME, NotificationManager.IMPORTANCE_LOW);
            channel.setShowBadge(true);
            channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_ID_ONE);
        builder.setContentTitle(title).setContentText(content).setSmallIcon(smallIconRes).setWhen(System.currentTimeMillis());
        if (intent != null) {
            builder.setContentIntent(intent);
        }
        if (remoteViews != null) {
            builder.setCustomContentView(remoteViews);
            builder.setCustomBigContentView(remoteViews);
            builder.setCustomHeadsUpContentView(remoteViews);
        }
        return builder.build();
    }

    public static void updateNotification(Context context, int notifyID, Notification notification) {
        if (null == context || null == notification) return;
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) {
            manager.notify(notifyID, notification);
        }
    }

    public static void cancelNotification(Context context, int notifyID) {
        if (null == context) return;
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) {
            manager.cancel(notifyID);
        }
    }

    private NotificationHelper() {
        List<String> cacheAppList = mAppInfoManager.getObservedAppList();
        if (cacheAppList.isEmpty()) {
            for (String name : defaultAppPackageNameArray) {
                mAppInfoManager.saveObservedPackageName(name);
            }
        }
    }

    public static NotificationHelper getInstance() {
        if (null == instance) {
            synchronized (NotificationHelper.class) {
                if (null == instance) {
                    instance = new NotificationHelper();
                }
            }
        }
        return instance;
    }

    public void destroy() {
//        mAppInfoList.clear();
        mUIHandler.removeCallbacksAndMessages(null);
        instance = null;
    }

    public boolean isEnableNotification() {
        return mAppInfoManager.isNotificationEnable();
    }

    public void setEnableNotification(boolean enable) {
        mAppInfoManager.saveNotificationEnable(enable);
    }

    public boolean isAllowOther() {
        return mAppInfoManager.isAllowOtherApp();
    }

    public void setAllowOther(boolean allowOther) {
        mAppInfoManager.setAllowOtherApp(allowOther);
    }

    public List<String> getPackageObserverList() {
        return mAppInfoManager.getObservedAppList();
    }

    public void removePackageName(String packageName) {
        mAppInfoManager.removeObservedPackageName(packageName);
    }

    public void addPackageName(String packageName) {
        mAppInfoManager.saveObservedPackageName(packageName);
    }

    /**
     * 添加全部短信应用包名
     * <p>短信应用包名随 ROM 不同，只添加 com.android.mms 会导致 Pixel 等
     * 使用 Google 信息的机型无法同步短信通知</p>
     */
    public void addSmsPackages() {
        for (String packageName : HealthConstant.PACKAGE_NAME_SMS_ARRAY) {
            addPackageName(packageName);
        }
    }

    /**
     * 移除全部短信应用包名
     */
    public void removeSmsPackages() {
        for (String packageName : HealthConstant.PACKAGE_NAME_SMS_ARRAY) {
            removePackageName(packageName);
        }
    }

   /* public List<AppInfo> getInstalledAppInfoList() {
        return mAppInfoList;
    }*/

    public boolean isSelectedApp(String packageName) {
        if (null == packageName || !isEnableNotification()) return false;
        boolean ret = isSmsPackage(packageName) ?
                isSmsPackageSelected() : getPackageObserverList().contains(packageName);
        if (!ret && isAllowOther()) {
            //短信应用由"短信"开关独立控制，不能被"其他应用"放行，避免重复归类
            if (isSmsPackage(packageName)) return false;
            ret = true;
            for (String defaultApp : defaultAppPackageNameArray) {
                if (defaultApp.equals(packageName)) {
                    ret = false;
                    break;
                }
            }
        }
        return ret;
    }

    /**
     * 是否为短信应用
     * <p>短信应用包名随 ROM 不同，例如 AOSP 系为 com.android.mms，
     * Pixel 等海外机型为 Google 信息(com.google.android.apps.messaging)，
     * 鸿蒙为 com.ohos.mms</p>
     *
     * @param packageName 应用包名
     * @return 是否短信应用
     */
    public static boolean isSmsPackage(String packageName) {
        if (TextUtils.isEmpty(packageName)) return false;
        for (String smsPackage : HealthConstant.PACKAGE_NAME_SMS_ARRAY) {
            if (smsPackage.equals(packageName)) return true;
        }
        return false;
    }

    /**
     * 短信同步是否已开启
     * <p>观察列表中只要包含任一短信应用包名即视为已开启，
     * 兼容旧版本只保存了 com.android.mms 的配置</p>
     *
     * @return 结果
     */
    public boolean isSmsPackageSelected() {
        List<String> appList = getPackageObserverList();
        for (String smsPackage : HealthConstant.PACKAGE_NAME_SMS_ARRAY) {
            if (appList.contains(smsPackage)) return true;
        }
        return false;
    }


    public static int getNotificationFlag(String packageName) {
        if (null == packageName) return 0;
        if (isSmsPackage(packageName)) return 1;
        int flag = 0;
        switch (packageName) {
            case HealthConstant.PACKAGE_NAME_WECHAT:
                flag = 2;
                break;
            case HealthConstant.PACKAGE_NAME_QQ:
                flag = 3;
                break;
            case HealthConstant.PACKAGE_NAME_DING_DING:
                flag = 4;
                break;
        }
        return flag;
    }

    public void checkAndHandleNotification(Context context, int op, StatusBarNotification sbn) {
        if (null == sbn || null == context) return;
        String packageName = sbn.getPackageName();
        if (TextUtils.equals(packageName, context.getPackageName())) {
            JL_Log.d(TAG, "checkAndHandleNotification", "self notification, ignore.");
            return;
        }
        if (!isSelectedApp(packageName)) {
            JL_Log.e(TAG, "checkAndHandleNotification", "no selected app. packageName = " + packageName);
            return;
        }
        if (mWatchManager.isFirmwareOTA()) {
            JL_Log.e(TAG, "checkAndHandleNotification", "Device is updating.");
            return;
        }
        Notification notification = sbn.getNotification();
        if (null == notification || isIgnoreNotification(notification)) {
            JL_Log.d(TAG, "checkAndHandleNotification", "ignore notification.");
            return;
        }
        Bundle bundle = notification.extras;
        CharSequence title = bundle.getCharSequence(Notification.EXTRA_TITLE);//通知title
        CharSequence content = bundle.getCharSequence(Notification.EXTRA_TEXT); //通知内容
        CharSequence bigText = null; //长文本
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            bigText = bundle.getCharSequence(Notification.EXTRA_BIG_TEXT);
        }
        CharSequence subContent = bundle.getCharSequence(Notification.EXTRA_SUB_TEXT); //通知内容子内容
        CharSequence externalContent = bundle.getCharSequence(Notification.EXTRA_INFO_TEXT); //额外信息
        CharSequence tickerText = notification.tickerText;
        long time = notification.when;
        int flags = notification.flags;
        String contentStr = getStr(content);
        String bigString = getStr(bigText);
        if (contentStr == null) {
            contentStr = bigString;
        } else {
            if (null != bigString && bigString.length() > contentStr.length()) {
                contentStr = bigString;
            }
        }
        if (contentStr == null) {
            contentStr = getStr(tickerText);
        }
        String category = null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            category = notification.category;
        }
        JL_Log.i(TAG, "checkAndHandleNotification", CalendarUtil.formatString("%s通知>>>>>>>包名：%s, 标题 : %s,\n内容 ：%s\n子段内容: %s\t" +
                        "额外信息：%s\t大号文本: %s,\ntickerText : %s\n时间 ：%s\t类型 : %s,\tflags = %d", (op == 1 ? "移除" : "推送"), packageName, title, content,
                subContent, externalContent, bigText, tickerText, FormatUtil.formatterTime(time), category, flags));
        if (TextUtils.isEmpty(contentStr)) return;
        if (category == null || category.equals(Notification.CATEGORY_MESSAGE)) { //只关心通知信息
            contentStr = removeInvisibleChars(formatContent(packageName, contentStr));
            String titleStr = removeInvisibleChars(getStr(title));
            if (TextUtils.isEmpty(contentStr)) {
                JL_Log.w(TAG, "checkAndHandleNotification", "content is empty after format.");
                return;
            }
            if (op == NotificationMsg.OP_PUSH && isDuplicateMessage(packageName, titleStr, contentStr, time)) {
                JL_Log.d(TAG, "checkAndHandleNotification", "duplicate notification, ignore.");
                return;
            }
            NotificationMsg msg = new NotificationMsg()
                    .setAppName(packageName)
                    .setTitle(titleStr)
                    .setContent(contentStr)
                    .setFlag(getNotificationFlag(packageName))
                    .setTime(time)
                    .setOp(op);
            if (op == NotificationMsg.OP_REMOVE) {
                mWatchManager.removeMessageInfo(msg, null);
            } else {
                mWatchManager.pushMessageInfo(msg, null);
            }
            Intent intent = new Intent(ACTION_NOTIFY_MESSAGE);
            intent.putExtra(EXTRA_NOTIFICATION_MSG, msg);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Icon icon;
                icon = notification.getSmallIcon();
                /*if (icon == null) {
                    icon = notification.getLargeIcon();
                }*/
                if (icon != null) {
                    JL_Log.w(TAG, "checkAndHandleNotification", "notification icon = " + icon);
                    intent.putExtra(EXTRA_NOTIFICATION_ICON, icon);
                }
            }
            context.sendBroadcast(intent);
        }
    }

    /*public void readInstalledAppList(OnReadAppListListener listener) {
        if (null == readAppListThread) {
            mOnReadAppListListener = listener;
            readAppListThread = new Thread(() -> {
                mAppInfoList = SystemUtil.getInstallApp(HealthApplication.getAppViewModel().getApplication(), true);
                if (mAppInfoList == null || mAppInfoList.isEmpty()) {
                    postAppListResult(mAppInfoList);
                    return;
                }
                sortAppList();
                postAppListResult(mAppInfoList);
            });
            readAppListThread.start();
        }
    }

    private void sortAppList() {
        List<AppInfo> result = new ArrayList<>();
        for (AppInfo info : mAppInfoList) {
            if (isSelectedApp(info)) {
                result.add(0, info);
            } else if (!info.isSystem() || HealthConstant.PACKAGE_NAME_SYS_MESSAGE.equals(info.getPackageName())) {
                result.add(info);
            }
        }
        mAppInfoList = result;
    }

    private void postAppListResult(final List<AppInfo> list) {
        if (null == mOnReadAppListListener) return;
        mUIHandler.post(() -> {
            if (mOnReadAppListListener != null) {
                mOnReadAppListListener.onResult(list);
            }
        });
    }*/

    private String getStr(CharSequence charSequence) {
        if (charSequence == null) return null;
        return charSequence.toString();
    }

    private String formatContent(String packageName, String content) {
        if (null == packageName) return content;
        if (HealthConstant.PACKAGE_NAME_WECHAT.equals(packageName)) {
            String pattern = "(\\[)(.+?)(\\])(.+?):";
            Pattern r = Pattern.compile(pattern);
            Matcher m = r.matcher(content);
            if (m.find()) {
                String sub = m.group();
                content = content.substring(sub.length());
                JL_Log.i(TAG, "formatContent", "find sub : " + sub + ", content = " + content);
            } else {
                JL_Log.i(TAG, "formatContent", "not find.");
            }
        }
        return content;
    }

    /**
     * 判断是否为不需要同步到设备的通知。
     * 分组汇总通知只是系统/应用对同类通知的聚合，不是真实消息；
     * 前台服务通知是应用常驻通知，也不属于用户消息。
     * 这两类通知如果下发，手表会出现“查看信息”等假消息，并可能与真实消息共用时间戳，导致列表显示异常。
     */
    private boolean isIgnoreNotification(Notification notification) {
        if (null == notification) return true;
        int flags = notification.flags;
        return (flags & Notification.FLAG_GROUP_SUMMARY) != 0
                || (flags & Notification.FLAG_FOREGROUND_SERVICE) != 0;
    }

    /**
     * 剔除通知文本中的不可见控制符。
     * 例如三星短信会在联系人名两侧添加 U+2068/U+2069（RTL 方向隔离符），
     * 手表字库不支持时会显示成多余符号。
     */
    private String removeInvisibleChars(String text) {
        if (TextUtils.isEmpty(text)) return text;
        return INVISIBLE_CHAR_PATTERN.matcher(text).replaceAll("");
    }

    /**
     * 判断消息是否为重复上报。
     * 部分系统（如 vivo/iQOO）在新短信到达或通知监听服务重连时，会重新上报通知栏中已有的通知，
     * 这些通知的包名、标题、内容、时间都没有变化，无需重复下发。
     * 这里按消息内容生成指纹而不是按 StatusBarNotification key，避免系统重新创建通知导致 key 变化时漏判。
     */
    private boolean isDuplicateMessage(String packageName, String title, String content, long time) {
        String fingerprint = packageName + "_" + title + "_" + content + "_" + time;
        if (mRecentMessageMap.put(fingerprint, Boolean.TRUE) != null) {
            return true;
        }
        if (mRecentMessageMap.size() > MAX_RECENT_MESSAGE_COUNT) {
            Iterator<String> iterator = mRecentMessageMap.keySet().iterator();
            if (iterator.hasNext()) {
                iterator.next();
                iterator.remove();
            }
        }
        return false;
    }
}
