package com.jieli.watchtesttool.ui.function.file.small.model;

import com.jieli.watchtesttool.ui.function.file.small.parser.SmallFileParser;

import java.util.Arrays;
import java.util.List;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 小文件内容
 * @since 2026/10/26
 */
public class SmallFileContent {
    private final byte type;
    private final short id;
    private final int size;
    private final byte[] rawData;
    private final List<SmallFileField> fields;

    public SmallFileContent(byte type, short id, int size, byte[] rawData, List<SmallFileField> fields) {
        this.type = type;
        this.id = id;
        this.size = size;
        this.rawData = rawData;
        this.fields = fields;
    }

    public byte getType() {
        return type;
    }

    public short getId() {
        return id;
    }

    public int getSize() {
        return size;
    }

    public byte[] getRawData() {
        return rawData;
    }

    public List<SmallFileField> getFields() {
        return fields;
    }

    /**
     * 将编辑后的字段写回数据
     *
     * @return 修改后的数据，字段校验失败返回 null
     */
    public byte[] applyFields() {
        if (null == rawData) return null;
        byte[] data = Arrays.copyOf(rawData, rawData.length);
        for (SmallFileField field : fields) {
            if (!field.apply(data)) return null;
        }
        if (SmallFileParser.isHealthType(type)) {
            SmallFileParser.updateHealthCrc(data);
        }
        return data;
    }
}
