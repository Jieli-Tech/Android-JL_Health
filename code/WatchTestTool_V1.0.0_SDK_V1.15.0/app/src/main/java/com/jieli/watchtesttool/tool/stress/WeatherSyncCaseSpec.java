package com.jieli.watchtesttool.tool.stress;

import android.bluetooth.BluetoothDevice;
import android.text.TextUtils;

import com.jieli.jl_rcsp.model.command.watch.PushInfoDataToDeviceCmd;
import com.jieli.watchtesttool.data.db.SensorDbBase;
import com.jieli.watchtesttool.data.db.weather.WeatherEntity;
import com.jieli.watchtesttool.tool.test.ITestTask;
import com.jieli.watchtesttool.tool.test.message.SyncWeatherTask;
import com.jieli.watchtesttool.ui.test.DeviceFunction;
import com.jieli.watchtesttool.util.WeatherUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 天气同步压测用例：从 WeatherDao 读取天气，无数据时构造默认天气
 * @since 2026/10/21
 */
public class WeatherSyncCaseSpec extends StressTestCaseSpec {

    private static final long serialVersionUID = 1L;

    private transient List<WeatherEntity> weatherCache;

    public WeatherSyncCaseSpec(String name, int count) {
        super(DeviceFunction.FUNC_WEATHER_SYNC, name, count);
    }

    @Override
    public String getSummary() {
        return getName() + " ×" + getCount();
    }

    @Override
    public void validate(TaskBuildContext context) {
        if (null == context.getWatchManager().getDeviceInfo()) {
            throw new IllegalArgumentException("设备未连接，无法进行天气同步压测");
        }
        loadWeathers(context);
    }

    @Override
    public List<ITestTask> createIterationTasks(TaskBuildContext context, int iteration) {
        loadWeathers(context);
        WeatherEntity entity = weatherCache.get((int) (Math.random() * weatherCache.size()));
        PushInfoDataToDeviceCmd.Weather weather = entity.convertData();
        SyncWeatherTask task = new SyncWeatherTask(context.getWatchManager(), 1, weather);
        String content = String.format(Locale.getDefault(), "同步天气：%s%s %d℃ 湿度%d%% %s",
                safe(entity.getProvince()), safe(entity.getCity()), entity.getTemperature(),
                entity.getHumidity(), WeatherUtil.getWeatherDesc(context.getAppContext(), entity.getWeather()));
        task.setTestCase(content);
        return Collections.singletonList(task);
    }

    private void loadWeathers(TaskBuildContext context) {
        if (null != weatherCache && !weatherCache.isEmpty()) return;
        String mac = context.getDeviceAddress();
        if (TextUtils.isEmpty(mac)) {
            BluetoothDevice device = context.getWatchManager().getConnectedDevice();
            mac = null == device ? "" : device.getAddress();
        }
        List<WeatherEntity> weathers = SensorDbBase.getInstance().weatherDao().queryWeathers(mac);
        if (null == weathers || weathers.isEmpty()) {
            weathers = createDefaultWeathers(mac);
        }
        weatherCache = weathers;
    }

    private List<WeatherEntity> createDefaultWeathers(String mac) {
        List<WeatherEntity> weathers = new ArrayList<>();
        long now = System.currentTimeMillis();

        WeatherEntity first = new WeatherEntity();
        first.setMac(mac);
        first.setTemperature(21);
        first.setHumidity(64);
        first.setWindDirection(WeatherUtil.WIND_SOUTHEAST);
        first.setWindPower(6);
        first.setWeather(WeatherUtil.WEATHER_CLEAR_TO_OVERCAST);
        first.setProvince("广东省");
        first.setCity("珠海市");
        first.setTime(now);
        weathers.add(first);

        WeatherEntity second = new WeatherEntity();
        second.setMac(mac);
        second.setTemperature(23);
        second.setHumidity(68);
        second.setWindDirection(WeatherUtil.WIND_SOUTHEAST);
        second.setWindPower(5);
        second.setWeather(WeatherUtil.WEATHER_SUNNY);
        second.setProvince("广东省");
        second.setCity("珠海市");
        second.setTime(now - 60 * 60 * 1000L);
        weathers.add(second);
        return weathers;
    }

    private String safe(String text) {
        return null == text ? "" : text;
    }
}
