package com.jieli.watchtesttool.tool.stress;

import android.bluetooth.BluetoothDevice;
import android.text.TextUtils;

import com.jieli.jl_rcsp.model.NotificationMsg;
import com.jieli.watchtesttool.data.db.SensorDbBase;
import com.jieli.watchtesttool.data.db.message.MessageEntity;
import com.jieli.watchtesttool.tool.test.ITestTask;
import com.jieli.watchtesttool.tool.test.message.SyncNotifyMessageTask;
import com.jieli.watchtesttool.ui.test.DeviceFunction;
import com.jieli.watchtesttool.util.MessageUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 消息同步压测用例：从 MessageDao 读取消息，无数据时构造默认消息
 * @since 2026/10/21
 */
public class MessageSyncCaseSpec extends StressTestCaseSpec {

    private static final long serialVersionUID = 1L;

    private transient List<MessageEntity> messageCache;

    public MessageSyncCaseSpec(String name, int count) {
        super(DeviceFunction.FUNC_MESSAGE_SYNC, name, count);
    }

    @Override
    public String getSummary() {
        return getName() + " ×" + getCount();
    }

    @Override
    public void validate(TaskBuildContext context) {
        if (null == context.getWatchManager().getDeviceInfo()) {
            throw new IllegalArgumentException("设备未连接，无法进行消息同步压测");
        }
        loadMessages(context);
    }

    @Override
    public List<ITestTask> createIterationTasks(TaskBuildContext context, int iteration) {
        loadMessages(context);
        MessageEntity entity = messageCache.get((int) (Math.random() * messageCache.size()));
        NotificationMsg message = entity.convertData();
        SyncNotifyMessageTask task = new SyncNotifyMessageTask(context.getWatchManager(), 1, message);
        String title = TextUtils.isEmpty(entity.getTitle()) ? "测试消息" : entity.getTitle();
        String content = TextUtils.isEmpty(entity.getContent()) ? "" : entity.getContent();
        task.setTestCase("同步消息(" + title + (content.isEmpty() ? "" : ": " + content) + ")");
        return Collections.singletonList(task);
    }

    private void loadMessages(TaskBuildContext context) {
        if (null != messageCache && !messageCache.isEmpty()) return;
        String mac = context.getDeviceAddress();
        if (TextUtils.isEmpty(mac)) {
            BluetoothDevice device = context.getWatchManager().getConnectedDevice();
            mac = null == device ? "" : device.getAddress();
        }
        List<MessageEntity> messages = SensorDbBase.getInstance().messageDao().queryMessages(mac);
        if (null == messages || messages.isEmpty()) {
            messages = createDefaultMessages(mac);
        }
        messageCache = messages;
    }

    private List<MessageEntity> createDefaultMessages(String mac) {
        List<MessageEntity> messages = new ArrayList<>();
        long now = System.currentTimeMillis();

        MessageEntity wechat = new MessageEntity();
        wechat.setMac(mac);
        wechat.setFlag(MessageUtil.FLAG_WECHAT);
        wechat.setPackageName(MessageUtil.getPackageName(MessageUtil.FLAG_WECHAT));
        wechat.setTitle("压测测试通知");
        wechat.setContent("来自微信的压测消息");
        wechat.setUpdateTime(now);
        messages.add(wechat);

        MessageEntity dingDing = new MessageEntity();
        dingDing.setMac(mac);
        dingDing.setFlag(MessageUtil.FLAG_DING_DING);
        dingDing.setPackageName(MessageUtil.getPackageName(MessageUtil.FLAG_DING_DING));
        dingDing.setTitle("压测测试通知2");
        dingDing.setContent("来自钉钉的压测消息");
        dingDing.setUpdateTime(now - 60 * 1000L);
        messages.add(dingDing);
        return messages;
    }
}
