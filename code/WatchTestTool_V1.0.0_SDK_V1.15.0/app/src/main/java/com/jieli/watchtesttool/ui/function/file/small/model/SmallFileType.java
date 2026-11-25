package com.jieli.watchtesttool.ui.function.file.small.model;

import android.content.Context;

import androidx.annotation.StringRes;

import com.jieli.jl_rcsp.model.command.file_op.SmallFileTransferCmd;
import com.jieli.watchtesttool.R;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 小文件类型
 * @since 2026/10/26
 */
public enum SmallFileType {
    CONTACTS(SmallFileTransferCmd.TYPE_CONTACTS, R.string.small_file_type_contacts),
    SPORTS_RECORD(SmallFileTransferCmd.TYPE_SPORTS_RECORD, R.string.small_file_type_sports_record),
    HEART_RATE(SmallFileTransferCmd.TYPE_HEART_RATE, R.string.small_file_type_heart_rate),
    BLOOD_OXYGEN(SmallFileTransferCmd.TYPE_BLOOD_OXYGEN, R.string.small_file_type_blood_oxygen),
    SLEEP(SmallFileTransferCmd.TYPE_SLEEP, R.string.small_file_type_sleep),
    STEP(SmallFileTransferCmd.TYPE_STEP, R.string.small_file_type_step);

    public static SmallFileType fromType(byte type) {
        for (SmallFileType fileType : values()) {
            if (fileType.type == type) {
                return fileType;
            }
        }
        return CONTACTS;
    }

    private final byte type;
    @StringRes
    private final int nameRes;

    SmallFileType(byte type, @StringRes int nameRes) {
        this.type = type;
        this.nameRes = nameRes;
    }

    public byte getType() {
        return type;
    }

    @StringRes
    public int getNameRes() {
        return nameRes;
    }

    public String getName(Context context) {
        return context.getString(nameRes);
    }
}
