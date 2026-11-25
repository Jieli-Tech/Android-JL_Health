package com.jieli.watchtesttool.tool.netproxy.socket;

import com.jieli.watchtesttool.tool.netproxy.config.NetProxyConfig;
import java.io.IOException;
import java.nio.channels.DatagramChannel;
import java.nio.channels.SocketChannel;
import java.util.Arrays;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * socket 句柄注册表。
 *
 * <p>设备侧 socket_id 为 1 字节，由 APP 分配并维护映射。</p>
 *
 * @author zqjasonZhong
 * @since 2026/10/28
 */
public class SocketRegistry {
    /* ==================== ③ 变量 ==================== */

    private final Map<Integer, SocketHandle> mSockets = new ConcurrentHashMap<>();
    private final boolean[] mUsedIds = new boolean[NetProxyConfig.MAX_SOCKET_ID + 1];
    private final Object mIdLock = new Object();

    /* ==================== ④ 函数 ==================== */

    public SocketHandle createTcp() {
        try {
            SocketChannel channel = SocketChannel.open();
            channel.configureBlocking(false);
            return register(new SocketHandle(0, channel));
        } catch (IOException e) {
            return null;
        }
    }

    public SocketHandle createUdp() {
        try {
            DatagramChannel channel = DatagramChannel.open();
            channel.configureBlocking(false);
            return register(new SocketHandle(0, channel));
        } catch (IOException e) {
            return null;
        }
    }

    public SocketHandle get(int id) {
        return mSockets.get(id);
    }

    public Collection<SocketHandle> getAll() {
        return mSockets.values();
    }

    public Map<Integer, SocketHandle> getSocketMap() {
        return mSockets;
    }

    public boolean close(int id) {
        SocketHandle handle = mSockets.remove(id);
        if (handle == null) return false;
        handle.close();
        releaseId(id);
        return true;
    }

    public void closeAll() {
        for (SocketHandle handle : mSockets.values()) {
            handle.close();
        }
        mSockets.clear();
        synchronized (mIdLock) {
            Arrays.fill(mUsedIds, false);
        }
    }

    private SocketHandle register(SocketHandle handle) {
        int id = allocateId();
        if (id < 0) {
            handle.close();
            return null;
        }
        SocketHandle target = handle.isTcp()
                ? new SocketHandle(id, handle.getTcpChannel())
                : new SocketHandle(id, handle.getUdpChannel());
        mSockets.put(id, target);
        return target;
    }

    private int allocateId() {
        synchronized (mIdLock) {
            for (int i = NetProxyConfig.MIN_SOCKET_ID; i <= NetProxyConfig.MAX_SOCKET_ID; i++) {
                if (!mUsedIds[i]) {
                    mUsedIds[i] = true;
                    return i;
                }
            }
        }
        return -1;
    }

    private void releaseId(int id) {
        synchronized (mIdLock) {
            if (id >= NetProxyConfig.MIN_SOCKET_ID && id <= NetProxyConfig.MAX_SOCKET_ID) {
                mUsedIds[id] = false;
            }
        }
    }
}
