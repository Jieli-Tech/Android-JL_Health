package com.jieli.watchtesttool.ui.function.file.small.model;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 小文件可编辑字段
 * @since 2026/10/26
 */
public class SmallFileField {
    private final String label;
    private String value;
    private final boolean editable;
    private final boolean numeric;
    private final int offset;
    private final int length;
    private final boolean littleEndian;
    private final long minValue;
    private final long maxValue;

    private SmallFileField(String label, String value, boolean editable, boolean numeric,
                           int offset, int length, boolean littleEndian, long minValue, long maxValue) {
        this.label = label;
        this.value = value;
        this.editable = editable;
        this.numeric = numeric;
        this.offset = offset;
        this.length = length;
        this.littleEndian = littleEndian;
        this.minValue = minValue;
        this.maxValue = maxValue;
    }

    public static SmallFileField readOnly(String label, String value) {
        return new SmallFileField(label, value, false, false, -1, 0, false, 0, 0);
    }

    public static SmallFileField number(String label, long value, int offset, int length,
                                        boolean littleEndian, long minValue, long maxValue) {
        return new SmallFileField(label, String.valueOf(value), true, true,
                offset, length, littleEndian, minValue, maxValue);
    }

    public static SmallFileField text(String label, String value, int offset, int length) {
        return new SmallFileField(label, value, true, false, offset, length, false, 0, 0);
    }

    public String getLabel() {
        return label;
    }

    public String getValue() {
        return value;
    }

    public void setValue(String value) {
        this.value = value;
    }

    public boolean isEditable() {
        return editable;
    }

    public boolean isNumeric() {
        return numeric;
    }

    /**
     * 将字段当前值写回数据
     *
     * @param data 目标数据
     * @return 是否成功
     */
    public boolean apply(byte[] data) {
        if (!editable) return true;
        if (null == data || offset < 0 || length <= 0 || offset + length > data.length) return false;
        if (!numeric) {
            byte[] bytes = value == null ? new byte[0] : value.getBytes(StandardCharsets.UTF_8);
            if (bytes.length > length) return false;
            Arrays.fill(data, offset, offset + length, (byte) 0);
            System.arraycopy(bytes, 0, data, offset, bytes.length);
            return true;
        }
        long number;
        try {
            number = Long.parseLong(null == value ? "" : value.trim());
        } catch (NumberFormatException e) {
            return false;
        }
        if (number < minValue || number > maxValue) return false;
        writeNumber(data, offset, length, littleEndian, number);
        return true;
    }

    public static long readNumber(byte[] data, int offset, int length, boolean littleEndian) {
        if (null == data || offset < 0 || length <= 0 || offset + length > data.length) return 0;
        long value = 0;
        if (littleEndian) {
            for (int i = length - 1; i >= 0; i--) {
                value = (value << 8) | (data[offset + i] & 0xFF);
            }
        } else {
            for (int i = 0; i < length; i++) {
                value = (value << 8) | (data[offset + i] & 0xFF);
            }
        }
        return value;
    }

    private static void writeNumber(byte[] data, int offset, int length, boolean littleEndian, long value) {
        if (littleEndian) {
            for (int i = 0; i < length; i++) {
                data[offset + i] = (byte) ((value >> (8 * i)) & 0xFF);
            }
        } else {
            for (int i = 0; i < length; i++) {
                data[offset + length - 1 - i] = (byte) ((value >> (8 * i)) & 0xFF);
            }
        }
    }
}
