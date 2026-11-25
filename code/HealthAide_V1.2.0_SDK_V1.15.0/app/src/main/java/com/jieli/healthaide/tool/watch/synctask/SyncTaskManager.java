package com.jieli.healthaide.tool.watch.synctask;

import android.bluetooth.BluetoothDevice;
import android.os.Handler;
import android.os.Looper;

import androidx.lifecycle.MutableLiveData;

import com.jieli.healthaide.HealthApplication;
import com.jieli.healthaide.tool.watch.WatchManager;
import com.jieli.jl_rcsp.constant.Command;
import com.jieli.jl_rcsp.constant.StateCode;
import com.jieli.jl_rcsp.constant.WatchError;
import com.jieli.jl_rcsp.interfaces.watch.OnWatchCallback;
import com.jieli.jl_rcsp.model.WatchConfigure;
import com.jieli.jl_rcsp.model.base.CommandBase;
import com.jieli.jl_rcsp.model.command.watch.SportsInfoStatusSyncCmd;
import com.jieli.jl_rcsp.task.smallfile.QueryFileTask;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.jl_rcsp.util.RcspUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * @author : chensenhua
 * @e-mail : chensenhua@zh-jieli.com
 * @date : 2021/6/15
 * @desc : 同步任务调度器
 * note: 服务器任务(0x1000-0x1FFF)与设备任务(0x2000-0x2FFF)分成两条独立队列调度。
 * 服务器任务走HTTP、设备任务走RSCP，两者互不阻塞，弱网时不会影响设备操作。
 */
public class SyncTaskManager extends OnWatchCallback implements SyncTaskFinishListener {
    private final static int MSG_ADD_WEATHER_TASK = 0x3621;
    private final static int MSG_TASK_TIMEOUT = 0x3622;
    /**
     * 设备任务超时时间。设备任务依赖RSCP回调，弱网或设备异常时可能收不到回调，
     * 超时后强制释放队列，避免后续任务被永久阻塞
     */
    private static final long DEVICE_TASK_TIMEOUT = 60 * 1000L;
    /**
     * 服务器任务超时时间。HTTP已配置读写超时，这里作为整体兜底
     */
    private static final long SERVER_TASK_TIMEOUT = 3 * 60 * 1000L;

    private final String tag = SyncTaskManager.class.getSimpleName();

    private final WatchManager mWatchManager = WatchManager.getInstance();

    private final Object mLock = new Object();
    private final TaskQueue mServerQueue = new TaskQueue("server");
    private final TaskQueue mDeviceQueue = new TaskQueue("device");

    private volatile static SyncTaskManager instance;
    private boolean isSupportSyncWeather = false;
    public MutableLiveData<Boolean> isSyncingLiveData = new MutableLiveData<>(false);

    private final Handler uiHandler = new Handler(Looper.getMainLooper(), msg -> {
        switch (msg.what){
            case MSG_ADD_WEATHER_TASK:{
                if (isSupportSyncWeather) {
                    addTask(new WeatherSyncTask(this, this));
                }
                break;
            }
            case MSG_TASK_TIMEOUT: {
                onTaskTimeout((TaskQueue) msg.obj);
                break;
            }
        }
        return true;
    });

    /**
     * 队列任务结束回调，构造阶段接入
     */
    private final SyncTaskFinishListener mServerTaskFinishListener = () -> onTaskFinish(mServerQueue);
    private final SyncTaskFinishListener mDeviceTaskFinishListener = () -> onTaskFinish(mDeviceQueue);

    private SyncTaskManager() {
        mServerQueue.finishListener = mServerTaskFinishListener;
        mDeviceQueue.finishListener = mDeviceTaskFinishListener;
        mWatchManager.registerOnWatchCallback(this);
        syncServerWhenLogin();
    }

    public static SyncTaskManager getInstance() {
        if (null == instance) {
            synchronized (SyncTaskManager.class) {
                if (null == instance) {
                    instance = new SyncTaskManager();
                }
            }
        }
        return instance;
    }

    public void destroy() {
        mWatchManager.unregisterOnWatchCallback(this);
        synchronized (mLock) {
            mServerQueue.clear();
            mDeviceQueue.clear();
        }
        uiHandler.removeCallbacksAndMessages(null);
        instance = null;
    }

    @Override
    public void onConnectStateChange(BluetoothDevice device, int status) {
        super.onConnectStateChange(device, status);
        JL_Log.w(tag, "onConnectStateChange", "status : " + status);
        dismissWaitingDialog();

        if (status != StateCode.CONNECTION_OK) {
            uiHandler.removeMessages(MSG_ADD_WEATHER_TASK);
        }
    }


    @Override
    public void onWatchSystemInit(int code) {
        super.onWatchSystemInit(code);
        boolean isSkip = mWatchManager.isBleChangeSpp();
        JL_Log.e(tag, "onWatchSystemInit", "code : " + code + ", isSkip = " + isSkip);
        if (code == 0) {
            if (isSkip) return;
            uiHandler.postDelayed(this::refreshTask, 300);
        }
    }

    @Override
    public void onFinish() {
        //设备任务断开连接时会回调该方法，兜底释放设备队列
        onTaskFinish(mDeviceQueue);
    }

    @Override
    public void onRcspCommand(BluetoothDevice device, CommandBase command) {
        //运动状态变化
        if (command.getId() == Command.CMD_SPORTS_INFO_STATUS_SYNC) {
            SportsInfoStatusSyncCmd sportsInfoStatusSyncCmd = (SportsInfoStatusSyncCmd) command;
            if (sportsInfoStatusSyncCmd.getParam() instanceof SportsInfoStatusSyncCmd.StartSportsParam) {
                SportsInfoStatusSyncCmd.StartSportsParam startSportsParam = (SportsInfoStatusSyncCmd.StartSportsParam) sportsInfoStatusSyncCmd.getParam();
                if (!isQueueEmpty(mDeviceQueue)) {
                    //设备任务正在执行, 放入任务队列等待开始
                    JL_Log.d(tag, "onRcspCommand", "add SyncSportsStatusTask");
                    addTask(new SyncSportsStatusTask(this));
                    return;
                }
                JL_Log.d(tag, "onRcspCommand", "toSportsUi ---> ");
                //没有任务在执行，直接开始运动;
                SyncSportsStatusTask.toSportsUi(startSportsParam.type);
            }
        }
    }

    public int addTask(AbstractSyncTask task) {
        return addTask(task, false);
    }

    public int addTask(AbstractSyncTask task, boolean isUrgent) {
        if (null == task) {
            JL_Log.w(tag, "addTask", "Task is null.");
            return WatchError.ERR_INVALID_PARAMETER;
        }
        TaskQueue queue = getTaskQueue(task.getType());
        synchronized (mLock) {
            if (queue.tasks.contains(task)) {
                JL_Log.w(tag, "addTask", "Task is exist. " + RcspUtil.formatInt(task.getType()));
                return WatchError.ERR_IN_PROGRESS;
            }
            //统一接管结束回调，保证任务结束时调度的是所属队列
            task.setFinishListener(queue.finishListener);
            if (isUrgent && !queue.tasks.isEmpty()) {
                queue.tasks.add(1, task);
            } else {
                queue.tasks.add(task);
            }
            if (queue.runningTask != null) {
                //该队列已有任务在执行，等待调度
                return WatchError.ERR_NONE;
            }
        }
        startTask(queue);
        return WatchError.ERR_NONE;
    }

    public void setSupportSyncWeather(boolean supportSyncWeather) {
        isSupportSyncWeather = supportSyncWeather;
    }

    public void addTaskDelay(AbstractSyncTask syncTask, int delayMs) {
        uiHandler.postDelayed(() -> addTask(syncTask), delayMs);
    }

    public void addWeatherTask(int delayMs) {
        uiHandler.removeMessages(MSG_ADD_WEATHER_TASK);
        uiHandler.sendEmptyMessageDelayed(MSG_ADD_WEATHER_TASK, delayMs);
    }

    public void refreshTask() {
//        syncTasks.clear();
        showWaitDialog();
        addTask(new RequestUidSyncTask(this));
        if (mWatchManager.isWatchSystemOk() && !mWatchManager.isBleChangeSpp()
                && !mWatchManager.isFirmwareOTA()
                && !mWatchManager.isOTAResource()
                && !mWatchManager.getDeviceInfo().isMandatoryUpgrade()) {
            WatchConfigure configure = mWatchManager.getWatchConfigure(mWatchManager.getConnectedDevice());
            boolean isExistSportRecord = configure == null || (configure.getSportHealthConfigure() != null
                    && configure.getSportHealthConfigure().getSportModeFunc() != null
                    && configure.getSportHealthConfigure().getSportModeFunc().isSupportRecord());
            if (isExistSportRecord) {
                addTask(new DeviceSportRecordSyncTaskModify(this));
            }
            boolean isExistSportMode = configure == null || (configure.getSportHealthConfigure() != null
                    && configure.getSportHealthConfigure().getSportModeFunc() != null
                    && (configure.getSportHealthConfigure().getSportModeFunc().isSupportInDoor()
                    || configure.getSportHealthConfigure().getSportModeFunc().isSupportOutDoor()));
            if (isExistSportMode) {
                JL_Log.d(tag, "refreshTask", "add SyncSportsStatusTask");
                addTask(new SyncSportsStatusTask(this));
            }
            boolean isExistStep = configure == null || (configure.getSportHealthConfigure() != null
                    && configure.getSportHealthConfigure().isExistGSensor()
                    && configure.getSportHealthConfigure().getGSensorFunc().isEnableSportStep());
            if (isExistStep) {
                addTask(new DeviceHealthDataSyncTask(QueryFileTask.TYPE_STEP, this));
            }
            boolean isExistRate = configure == null || (configure.getSportHealthConfigure() != null
                    && configure.getSportHealthConfigure().isExistRate()
                    && configure.getSportHealthConfigure().getRateFunc().isOpen());
            if (isExistRate) {
                addTask(new DeviceHealthDataSyncTask(QueryFileTask.TYPE_HEART_RATE, this));
            }
            boolean isExistSleep = configure == null || (configure.getSportHealthConfigure() != null
                    && configure.getSportHealthConfigure().getCombineFunc() != null
                    && configure.getSportHealthConfigure().getCombineFunc().isSupportSleepDetection());
            if (isExistSleep) {
                addTask(new DeviceHealthDataSyncTask(QueryFileTask.TYPE_SLEEP, this));
            }
            boolean isExistBloodOxygen = configure == null || (configure.getSportHealthConfigure() != null
                    && configure.getSportHealthConfigure().isExistBloodOxygen()
                    && configure.getSportHealthConfigure().getBloodOxygenFunc().isOpen());
            if (isExistBloodOxygen) {
                addTask(new DeviceHealthDataSyncTask(QueryFileTask.TYPE_BLOOD_OXYGEN, this));
            }
            boolean isExistHealthData = configure == null || (configure.getSportHealthConfigure() != null
                    && (configure.getSportHealthConfigure().isExistGSensor() || configure.getSportHealthConfigure().isExistRate()
                    || configure.getSportHealthConfigure().isExistBloodOxygen()));
            if (isExistHealthData) {
                addTask(new RealTimeHealthDataSyncTask(this));
            }
            boolean isSyncWeather = configure == null || (configure.getFunctionOption() != null
                    && configure.getFunctionOption().isSupportWeatherSync());
            if (isSyncWeather) {
                addTask(new WeatherSyncTask(this, this));
            }
            addTask(new DeviceLogcatSyncTask(HealthApplication.getAppViewModel().getApplication(), this));
        }
        addTask(new ServerHealthDataSyncTask(this));
        addTask(new DownloadSportsRecordSyncTask(this));
        addTask(new UploadSportsRecordSyncTask(this));
    }

    /**
     * 根据任务类型获取所属队列
     *
     * @param type int 任务类型
     * @return TaskQueue 任务队列
     */
    private TaskQueue getTaskQueue(int type) {
        return AbstractSyncTask.isServerTask(type) ? mServerQueue : mDeviceQueue;
    }

    /**
     * 启动队列头部的任务
     *
     * @param queue TaskQueue 任务队列
     */
    private void startTask(TaskQueue queue) {
        AbstractSyncTask task;
        synchronized (mLock) {
            if (queue.runningTask != null) return; //已有任务在执行
            if (queue.tasks.isEmpty()) {
                JL_Log.i(tag, "startTask", queue.name + " task list is empty.");
                updateSyncingState();
                return;
            }
            task = queue.tasks.get(0);
            queue.runningTask = task;
        }
        JL_Log.i(tag, "startTask", "启动SyncTask. task : " + task.getClass().getSimpleName());
        //启动超时兜底，避免任务悬挂导致队列永久阻塞
        uiHandler.removeMessages(MSG_TASK_TIMEOUT, queue);
        uiHandler.sendMessageDelayed(uiHandler.obtainMessage(MSG_TASK_TIMEOUT, queue),
                AbstractSyncTask.isServerTask(task.getType()) ? SERVER_TASK_TIMEOUT : DEVICE_TASK_TIMEOUT);
        task.start();
    }

    /**
     * 任务结束，释放队列并调度下一个任务
     *
     * @param queue TaskQueue 任务队列
     */
    private void onTaskFinish(TaskQueue queue) {
        //切换到主线程
        uiHandler.post(() -> {
            synchronized (mLock) {
                AbstractSyncTask runningTask = queue.runningTask;
                if (runningTask != null) {
                    queue.tasks.remove(runningTask);
                    queue.runningTask = null;
                    JL_Log.i(tag, "onFinish", "结束任务. task : " + runningTask.getClass().getSimpleName());
                }
            }
            uiHandler.removeMessages(MSG_TASK_TIMEOUT, queue);
            updateSyncingState();
            startTask(queue);
        });
    }

    /**
     * 任务超时，强制释放队列并调度下一个任务
     *
     * @param queue TaskQueue 任务队列
     */
    private void onTaskTimeout(TaskQueue queue) {
        synchronized (mLock) {
            if (queue.runningTask == null) return;
            JL_Log.e(tag, "onTaskTimeout", queue.name + " task timeout. task : " + queue.runningTask.getClass().getSimpleName());
            queue.tasks.remove(queue.runningTask);
            queue.runningTask = null;
        }
        updateSyncingState();
        startTask(queue);
    }

    private boolean isQueueEmpty(TaskQueue queue) {
        synchronized (mLock) {
            return queue.tasks.isEmpty();
        }
    }

    /**
     * 两条队列都空闲时才结束同步状态
     */
    private void updateSyncingState() {
        boolean syncing;
        synchronized (mLock) {
            syncing = !mServerQueue.tasks.isEmpty() || !mDeviceQueue.tasks.isEmpty();
        }
        isSyncingLiveData.postValue(syncing);
    }

    /**
     * 看实际效果决定是登录同步服务器数据，还是连接成功同步
     */
    private void syncServerWhenLogin() {
        uiHandler.post(() -> {
            showWaitDialog();
            refreshTask();
        });
    }

    private void showWaitDialog() {
        isSyncingLiveData.postValue(true);
    }

    private void dismissWaitingDialog() {
        isSyncingLiveData.postValue(false);
    }

    private static class TaskQueue {
        final String name;
        final List<AbstractSyncTask> tasks = new ArrayList<>();
        AbstractSyncTask runningTask;
        SyncTaskFinishListener finishListener;

        TaskQueue(String name) {
            this.name = name;
        }

        void clear() {
            tasks.clear();
            runningTask = null;
        }
    }
}
