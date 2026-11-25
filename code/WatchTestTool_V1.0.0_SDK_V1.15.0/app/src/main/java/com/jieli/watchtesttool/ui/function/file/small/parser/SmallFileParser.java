package com.jieli.watchtesttool.ui.function.file.small.parser;

import android.content.Context;

import com.jieli.jl_rcsp.model.command.file_op.SmallFileTransferCmd;
import com.jieli.jl_rcsp.util.CHexConver;
import com.jieli.jl_rcsp.util.RcspUtil;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.data.bean.CalendarUtil;
import com.jieli.watchtesttool.ui.function.file.small.model.SmallFileField;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 小文件协议解析
 * @since 2026/10/26
 */
public class SmallFileParser {
    private static final int HEALTH_HEADER_LEN = 11;
    private static final int CONTACT_ITEM_LEN = 40;
    private static final int CONTACT_TEXT_LEN = 20;

    public static List<SmallFileField> parse(Context context, byte type, byte[] data) {
        List<SmallFileField> fields = new ArrayList<>();
        if (null == data || data.length == 0) return fields;
        switch (type) {
            case SmallFileTransferCmd.TYPE_CONTACTS:
                parseContacts(context, fields, data);
                break;
            case SmallFileTransferCmd.TYPE_SPORTS_RECORD:
                parseSportRecord(context, fields, data);
                break;
            case SmallFileTransferCmd.TYPE_HEART_RATE:
            case SmallFileTransferCmd.TYPE_BLOOD_OXYGEN:
            case SmallFileTransferCmd.TYPE_SLEEP:
            case SmallFileTransferCmd.TYPE_STEP:
                parseHealthFile(context, fields, type, data);
                break;
            default:
                addRaw(context, fields, data, 0);
                break;
        }
        return fields;
    }

    public static boolean isHealthType(byte type) {
        return type == SmallFileTransferCmd.TYPE_HEART_RATE
                || type == SmallFileTransferCmd.TYPE_BLOOD_OXYGEN
                || type == SmallFileTransferCmd.TYPE_SLEEP
                || type == SmallFileTransferCmd.TYPE_STEP;
    }

    /**
     * 修改健康数据后更新文件头校验码，使设备/APP识别到数据变化
     *
     * @param data 文件数据
     */
    public static void updateHealthCrc(byte[] data) {
        if (null == data || data.length < 7) return;
        int crc = ((data[5] & 0xFF) << 8) | (data[6] & 0xFF);
        crc = (crc + 1) & 0xFFFF;
        data[5] = (byte) ((crc >> 8) & 0xFF);
        data[6] = (byte) (crc & 0xFF);
    }

    /**
     * 生成新增小文件的默认数据
     *
     * @param type 文件类型
     * @return 默认数据
     */
    public static byte[] createDefaultData(byte type) {
        switch (type) {
            case SmallFileTransferCmd.TYPE_CONTACTS:
                return createContactsData();
            case SmallFileTransferCmd.TYPE_SPORTS_RECORD:
                return createSportRecordData();
            case SmallFileTransferCmd.TYPE_HEART_RATE:
                return createHealthData(type, new byte[]{60}, 5);
            case SmallFileTransferCmd.TYPE_BLOOD_OXYGEN:
                return createHealthData(type, new byte[]{(byte) 98}, 5);
            case SmallFileTransferCmd.TYPE_SLEEP:
                return createHealthData(type, new byte[]{0x01, 60}, 0xFF);
            case SmallFileTransferCmd.TYPE_STEP:
                return createHealthData(type, new byte[]{0x03, (byte) 0xE8, 0x01, (byte) 0xF4, 0x00, 0x32}, 5);
            default:
                return new byte[1024];
        }
    }

    private static void parseContacts(Context context, List<SmallFileField> fields, byte[] data) {
        int offset = 0;
        int index = 1;
        while (offset + CONTACT_ITEM_LEN <= data.length) {
            fields.add(SmallFileField.text(String.format(Locale.getDefault(), "%s %d",
                            context.getString(R.string.small_file_field_contact_name), index),
                    readText(data, offset, CONTACT_TEXT_LEN), offset, CONTACT_TEXT_LEN));
            fields.add(SmallFileField.text(String.format(Locale.getDefault(), "%s %d",
                            context.getString(R.string.small_file_field_contact_phone), index),
                    readText(data, offset + CONTACT_TEXT_LEN, CONTACT_TEXT_LEN),
                    offset + CONTACT_TEXT_LEN, CONTACT_TEXT_LEN));
            offset += CONTACT_ITEM_LEN;
            index++;
        }
        if (offset < data.length) {
            addRaw(context, fields, data, offset);
        }
    }

    private static void parseHealthFile(Context context, List<SmallFileField> fields, byte type, byte[] data) {
        if (data.length < HEALTH_HEADER_LEN) {
            addRaw(context, fields, data, 0);
            return;
        }
        int year = CHexConver.bytesToInt(data[1], data[2]);
        int month = data[3] & 0xFF;
        int day = data[4] & 0xFF;
        int interval = data[8] & 0xFF;
        fields.add(SmallFileField.readOnly(context.getString(R.string.small_file_field_type),
                String.valueOf(type & 0xFF)));
        fields.add(SmallFileField.readOnly(context.getString(R.string.small_file_field_date),
                String.format(Locale.getDefault(), "%04d-%02d-%02d", year, month, day)));
        fields.add(SmallFileField.readOnly(context.getString(R.string.small_file_field_crc),
                hex(data, 5, 2)));
        fields.add(SmallFileField.readOnly(context.getString(R.string.small_file_field_version),
                String.valueOf(data[7] & 0xFF)));
        fields.add(SmallFileField.number(context.getString(R.string.small_file_field_interval_min),
                interval, 8, 1, false, 0, 255));
        fields.add(SmallFileField.readOnly(context.getString(R.string.small_file_field_reserved),
                hex(data, 9, 2)));

        int offset = HEALTH_HEADER_LEN;
        while (offset + 4 <= data.length) {
            int hour = data[offset] & 0xFF;
            int minute = data[offset + 1] & 0xFF;
            int dataLen = (int) SmallFileField.readNumber(data, offset + 2, 2, false);
            int contentOffset = offset + 4;
            if (contentOffset + dataLen > data.length) {
                addRaw(context, fields, data, offset);
                return;
            }
            if (hour == 0xFF && minute == 0xFF) {
                parseSleepAnalysis(context, fields, data, contentOffset, dataLen);
            } else if (hour <= 24 && minute <= 60) {
                long timeMillis = toTimeMillis(year, month, day, hour, minute);
                switch (type) {
                    case SmallFileTransferCmd.TYPE_HEART_RATE:
                    case SmallFileTransferCmd.TYPE_BLOOD_OXYGEN:
                        parseValueEntries(context, fields, type, data, contentOffset, dataLen, timeMillis, interval);
                        break;
                    case SmallFileTransferCmd.TYPE_SLEEP:
                        parseSleepEntries(context, fields, data, contentOffset, dataLen, timeMillis);
                        break;
                    case SmallFileTransferCmd.TYPE_STEP:
                        parseStepEntries(context, fields, data, contentOffset, dataLen, timeMillis, interval);
                        break;
                }
            } else {
                addRaw(context, fields, data, offset);
                return;
            }
            offset = contentOffset + dataLen;
        }
        if (offset < data.length) {
            addRaw(context, fields, data, offset);
        }
    }

    private static void parseValueEntries(Context context, List<SmallFileField> fields, byte type,
                                          byte[] data, int offset, int dataLen, long timeMillis, int interval) {
        int labelRes = type == SmallFileTransferCmd.TYPE_HEART_RATE
                ? R.string.small_file_field_heart_rate : R.string.small_file_field_blood_oxygen;
        String label = context.getString(labelRes);
        for (int i = 0; i < dataLen; i++) {
            long millis = timeMillis + (long) interval * i * 60_000L;
            fields.add(SmallFileField.number(String.format(Locale.getDefault(), "%s %s", label, formatTime(millis)),
                    data[offset + i] & 0xFF, offset + i, 1, false, 0, 255));
        }
    }

    private static void parseSleepEntries(Context context, List<SmallFileField> fields,
                                          byte[] data, int offset, int dataLen, long timeMillis) {
        String typeLabel = context.getString(R.string.small_file_field_sleep_type);
        String durationLabel = context.getString(R.string.small_file_field_duration);
        long millis = timeMillis;
        for (int i = 0; i + 2 <= dataLen; i += 2) {
            String time = formatTime(millis);
            fields.add(SmallFileField.number(String.format(Locale.getDefault(), "%s %s", typeLabel, time),
                    data[offset + i] & 0xFF, offset + i, 1, false, 0, 255));
            int minutes = data[offset + i + 1] & 0xFF;
            fields.add(SmallFileField.number(String.format(Locale.getDefault(), "%s %s", durationLabel, time),
                    minutes, offset + i + 1, 1, false, 0, 255));
            millis += minutes * 60_000L;
        }
        if (dataLen % 2 != 0) {
            addRaw(context, fields, data, offset + dataLen - 1);
        }
    }

    private static void parseSleepAnalysis(Context context, List<SmallFileField> fields,
                                           byte[] data, int offset, int dataLen) {
        if (dataLen < 7) {
            addRaw(context, fields, data, offset);
            return;
        }
        int[] labelResArray = new int[]{
                R.string.small_file_field_sleep_score,
                R.string.small_file_field_deep_ratio,
                R.string.small_file_field_light_ratio,
                R.string.small_file_field_rem_ratio,
                R.string.small_file_field_duration_appraisal,
                R.string.small_file_field_deep_continuous,
                R.string.small_file_field_awake_count
        };
        for (int i = 0; i < labelResArray.length; i++) {
            fields.add(SmallFileField.number(context.getString(labelResArray[i]),
                    data[offset + i] & 0xFF, offset + i, 1, false, 0, 255));
        }
        if (dataLen > labelResArray.length) {
            addRaw(context, fields, data, offset + labelResArray.length);
        }
    }

    private static void parseStepEntries(Context context, List<SmallFileField> fields, byte[] data,
                                         int offset, int dataLen, long timeMillis, int interval) {
        String stepLabel = context.getString(R.string.small_file_field_step);
        String distanceLabel = context.getString(R.string.small_file_field_distance);
        String calorieLabel = context.getString(R.string.small_file_field_calorie);
        int i = 0;
        for (; i + 6 <= dataLen; i += 6) {
            long millis = timeMillis + (long) interval * (i / 6) * 60_000L;
            String time = formatTime(millis);
            fields.add(SmallFileField.number(String.format(Locale.getDefault(), "%s %s", stepLabel, time),
                    SmallFileField.readNumber(data, offset + i, 2, false),
                    offset + i, 2, false, 0, 65535));
            fields.add(SmallFileField.number(String.format(Locale.getDefault(), "%s %s", distanceLabel, time),
                    SmallFileField.readNumber(data, offset + i + 2, 2, false),
                    offset + i + 2, 2, false, 0, 65535));
            fields.add(SmallFileField.number(String.format(Locale.getDefault(), "%s %s", calorieLabel, time),
                    SmallFileField.readNumber(data, offset + i + 4, 2, false),
                    offset + i + 4, 2, false, 0, 65535));
        }
        if (i < dataLen) {
            addRaw(context, fields, data, offset + i);
        }
    }

    private static void parseSportRecord(Context context, List<SmallFileField> fields, byte[] data) {
        if (data.length < 13) {
            addRaw(context, fields, data, 0);
            return;
        }
        fields.add(SmallFileField.number(context.getString(R.string.small_file_field_sport_mode),
                data[0] & 0xFF, 0, 1, false, 0, 255));
        fields.add(SmallFileField.readOnly(context.getString(R.string.small_file_field_version),
                String.valueOf(data[1] & 0xFF)));
        fields.add(SmallFileField.number(context.getString(R.string.small_file_field_interval_sec),
                data[2] & 0xFF, 2, 1, false, 0, 255));
        fields.add(SmallFileField.readOnly(context.getString(R.string.small_file_field_reserved),
                hex(data, 3, 10)));

        int index = 13;
        int packet = 1;
        while (index + 2 <= data.length) {
            int flag = data[index] & 0xFF;
            int len = data[index + 1] & 0xFF;
            int contentOffset = index + 2;
            if (contentOffset + len > data.length) {
                addRaw(context, fields, data, index);
                return;
            }
            if (flag == 0 || flag == 2 || flag == 0xFF) {
                int labelRes = flag == 0 ? R.string.small_file_field_start_time
                        : flag == 2 ? R.string.small_file_field_pause_time
                        : R.string.small_file_field_end_time;
                long time = RcspUtil.intToTime((int) SmallFileField.readNumber(data, contentOffset, 4, true));
                fields.add(SmallFileField.readOnly(context.getString(labelRes),
                        CalendarUtil.serverDateFormat().format(new Date(time))));
                if (flag == 0xFF) {
                    index = contentOffset + len;
                    break;
                }
            } else if (flag == 1 && len >= 5) {
                fields.add(SmallFileField.number(String.format(context.getString(
                                R.string.small_file_field_packet_heart), packet),
                        data[contentOffset] & 0xFF, contentOffset, 1, false, 0, 255));
                fields.add(SmallFileField.number(String.format(context.getString(
                                R.string.small_file_field_packet_cadence), packet),
                        SmallFileField.readNumber(data, contentOffset + 1, 2, true),
                        contentOffset + 1, 2, true, 0, 65535));
                fields.add(SmallFileField.number(String.format(context.getString(
                                R.string.small_file_field_packet_speed), packet),
                        SmallFileField.readNumber(data, contentOffset + 3, 2, true),
                        contentOffset + 3, 2, true, 0, 65535));
                packet++;
            } else if (flag == 3 && len >= 3) {
                fields.add(SmallFileField.number(String.format(context.getString(
                                R.string.small_file_field_packet_pace), packet),
                        SmallFileField.readNumber(data, contentOffset, 2, true),
                        contentOffset, 2, true, 0, 65535));
                fields.add(SmallFileField.number(String.format(context.getString(
                                R.string.small_file_field_packet_km), packet),
                        data[contentOffset + 2] & 0xFF, contentOffset + 2, 1, false, 0, 255));
                packet++;
            } else {
                fields.add(SmallFileField.readOnly(String.format(context.getString(
                                R.string.small_file_field_packet_data), packet),
                        hex(data, contentOffset, len)));
                packet++;
            }
            index = contentOffset + len;
        }

        if (index + 2 <= data.length) {
            fields.add(SmallFileField.number(context.getString(R.string.small_file_field_duration),
                    SmallFileField.readNumber(data, index, 2, true), index, 2, true, 0, 65535));
            index += 2;
        }
        if (index + 4 <= data.length) {
            fields.add(SmallFileField.readOnly(context.getString(R.string.small_file_field_reserved),
                    hex(data, index, 4)));
            index += 4;
        }
        if (index + 2 <= data.length) {
            fields.add(SmallFileField.number(context.getString(R.string.small_file_field_distance),
                    SmallFileField.readNumber(data, index, 2, true), index, 2, true, 0, 65535));
            index += 2;
        }
        if (index + 2 <= data.length) {
            fields.add(SmallFileField.number(context.getString(R.string.small_file_field_calorie),
                    SmallFileField.readNumber(data, index, 2, true), index, 2, true, 0, 65535));
            index += 2;
        }
        if (index + 4 <= data.length) {
            fields.add(SmallFileField.number(context.getString(R.string.small_file_field_step),
                    SmallFileField.readNumber(data, index, 4, true), index, 4, true, 0, 0xFFFFFFFFL));
            index += 4;
        }
        if (index + 1 <= data.length) {
            fields.add(SmallFileField.number(context.getString(R.string.small_file_field_recovery_hour),
                    data[index] & 0xFF, index, 1, false, 0, 255));
            index++;
        }
        if (index + 1 <= data.length) {
            fields.add(SmallFileField.number(context.getString(R.string.small_file_field_recovery_minute),
                    data[index] & 0xFF, index, 1, false, 0, 255));
            index++;
        }
        if (index + 1 <= data.length) {
            fields.add(SmallFileField.number(context.getString(R.string.small_file_field_heart_mode),
                    data[index] & 0xFF, index, 1, false, 0, 255));
            index++;
        }
        if (index + 20 <= data.length) {
            fields.add(SmallFileField.readOnly(context.getString(R.string.small_file_field_intensity),
                    hex(data, index, 20)));
        } else if (index < data.length) {
            addRaw(context, fields, data, index);
        }
    }

    private static void addRaw(Context context, List<SmallFileField> fields, byte[] data, int offset) {
        if (null == data || offset < 0 || offset >= data.length) return;
        fields.add(SmallFileField.readOnly(context.getString(R.string.small_file_field_data),
                hex(data, offset, data.length - offset)));
    }

    private static byte[] createContactsData() {
        byte[] data = new byte[CONTACT_ITEM_LEN];
        byte[] name = "Test".getBytes(StandardCharsets.UTF_8);
        byte[] phone = "123456789".getBytes(StandardCharsets.UTF_8);
        System.arraycopy(name, 0, data, 0, Math.min(name.length, CONTACT_TEXT_LEN));
        System.arraycopy(phone, 0, data, CONTACT_TEXT_LEN, Math.min(phone.length, CONTACT_TEXT_LEN));
        return data;
    }

    private static byte[] createHealthData(byte type, byte[] payload, int interval) {
        Calendar calendar = Calendar.getInstance();
        ByteBuffer buffer = ByteBuffer.allocate(HEALTH_HEADER_LEN + 4 + payload.length);
        buffer.put(type);
        buffer.putShort((short) calendar.get(Calendar.YEAR));
        buffer.put((byte) (calendar.get(Calendar.MONTH) + 1));
        buffer.put((byte) calendar.get(Calendar.DAY_OF_MONTH));
        buffer.putShort((short) 0);
        buffer.put((byte) 0);
        buffer.put((byte) interval);
        buffer.putShort((short) 0);
        buffer.put((byte) calendar.get(Calendar.HOUR_OF_DAY));
        buffer.put((byte) calendar.get(Calendar.MINUTE));
        buffer.putShort((short) payload.length);
        buffer.put(payload);
        return buffer.array();
    }

    private static byte[] createSportRecordData() {
        int now = RcspUtil.time2Int(System.currentTimeMillis());
        ByteBuffer buffer = ByteBuffer.allocate(69).order(ByteOrder.LITTLE_ENDIAN);
        buffer.put((byte) 0x01);
        buffer.put((byte) 0x00);
        buffer.put((byte) 5);
        buffer.put((byte) 0xEE);
        buffer.put(new byte[9]);
        buffer.put((byte) 0);
        buffer.put((byte) 4);
        buffer.putInt(now);
        buffer.put((byte) 1);
        buffer.put((byte) 5);
        buffer.put((byte) 100);
        buffer.putShort((short) 120);
        buffer.putShort((short) 800);
        buffer.put((byte) 0xFF);
        buffer.put((byte) 4);
        buffer.putInt(now + 600);
        buffer.putShort((short) 600);
        buffer.put(new byte[4]);
        buffer.putShort((short) 100);
        buffer.putShort((short) 50);
        buffer.putInt(1000);
        buffer.put((byte) 0);
        buffer.put((byte) 0);
        buffer.put((byte) 0);
        buffer.put(new byte[20]);
        return buffer.array();
    }

    private static long toTimeMillis(int year, int month, int day, int hour, int minute) {
        Calendar calendar = Calendar.getInstance();
        calendar.set(year, Math.max(month - 1, 0), day, hour, minute, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        return calendar.getTimeInMillis();
    }

    private static String formatTime(long timeMillis) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(timeMillis);
        return String.format(Locale.getDefault(), "%02d:%02d",
                calendar.get(Calendar.HOUR_OF_DAY), calendar.get(Calendar.MINUTE));
    }

    private static String readText(byte[] data, int offset, int length) {
        if (null == data || offset < 0 || length <= 0 || offset + length > data.length) return "";
        int end = offset + length;
        for (int i = offset; i < end; i++) {
            if (data[i] == 0) {
                end = i;
                break;
            }
        }
        return new String(data, offset, end - offset, StandardCharsets.UTF_8).trim();
    }

    private static String hex(byte[] data, int offset, int length) {
        if (null == data || offset < 0 || length <= 0 || offset + length > data.length) return "";
        StringBuilder builder = new StringBuilder(length * 2);
        for (int i = offset; i < offset + length; i++) {
            builder.append(String.format(Locale.ROOT, "%02X", data[i] & 0xFF));
        }
        return builder.toString();
    }
}
