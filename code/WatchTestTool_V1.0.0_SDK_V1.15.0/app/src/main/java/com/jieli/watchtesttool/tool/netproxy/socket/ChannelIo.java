package com.jieli.watchtesttool.tool.netproxy.socket;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.ClosedChannelException;
import java.nio.channels.DatagramChannel;
import java.nio.channels.SelectableChannel;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.SocketChannel;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * NIO 读写与超时辅助。
 *
 * <p>所有 channel 均以非阻塞模式使用，超时通过临时 Selector 实现。</p>
 *
 * @author zqjasonZhong
 * @since 2026/10/28
 */
public final class ChannelIo {
    /* ==================== ① 常量 ==================== */

    /**
     * IO 错误。
     */
    public static final int IO_ERROR = -1;
    /**
     * 超时 / 无数据。
     */
    public static final int IO_TIMEOUT = -2;
    /**
     * 对端关闭。
     */
    public static final int IO_CLOSED = 0;

    /* ==================== ② 常量函数 ==================== */

    private ChannelIo() {
    }

    /**
     * 非阻塞连接。
     *
     * @param channel   通道
     * @param address   目标地址
     * @param timeoutMs 超时
     * @return true 表示连接成功
     */
    public static boolean connect(SocketChannel channel, InetSocketAddress address, int timeoutMs) {
        if (channel == null || address == null) return false;
        try {
            channel.configureBlocking(false);
            if (channel.isConnected()) return true;
            if (channel.connect(address)) return true;
            long deadline = System.currentTimeMillis() + Math.max(1, timeoutMs);
            while (System.currentTimeMillis() < deadline) {
                if (channel.finishConnect()) return true;
                waitFor(channel, SelectionKey.OP_CONNECT, remaining(deadline));
            }
            return channel.isConnected();
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * TCP 读取。
     *
     * @param channel   通道
     * @param buffer    缓冲区
     * @param timeoutMs 超时
     * @return 读取字节数；0 对端关闭；-2 超时；-1 错误
     */
    public static int read(SocketChannel channel, ByteBuffer buffer, int timeoutMs) {
        if (channel == null || buffer == null) return IO_ERROR;
        try {
            int read = channel.read(buffer);
            if (read > 0) return read;
            if (read < 0) return IO_CLOSED;
            if (timeoutMs <= 0) return IO_TIMEOUT;
            long deadline = System.currentTimeMillis() + timeoutMs;
            while (System.currentTimeMillis() < deadline) {
                waitFor(channel, SelectionKey.OP_READ, remaining(deadline));
                read = channel.read(buffer);
                if (read > 0) return read;
                if (read < 0) return IO_CLOSED;
            }
            return IO_TIMEOUT;
        } catch (ClosedChannelException e) {
            return IO_CLOSED;
        } catch (Exception e) {
            return IO_ERROR;
        }
    }

    /**
     * TCP 写入。
     *
     * @param channel   通道
     * @param buffer    缓冲区
     * @param timeoutMs 超时
     * @return 写入字节数；-1 错误
     */
    public static int write(SocketChannel channel, ByteBuffer buffer, int timeoutMs) {
        if (channel == null || buffer == null) return IO_ERROR;
        if (!buffer.hasRemaining()) return 0;
        int total = 0;
        long deadline = System.currentTimeMillis() + Math.max(1, timeoutMs);
        try {
            while (buffer.hasRemaining()) {
                int write = channel.write(buffer);
                if (write > 0) {
                    total += write;
                    continue;
                }
                if (System.currentTimeMillis() >= deadline) return IO_ERROR;
                waitFor(channel, SelectionKey.OP_WRITE, remaining(deadline));
            }
            return total;
        } catch (Exception e) {
            return IO_ERROR;
        }
    }

    /**
     * UDP 接收。
     *
     * @param channel   通道
     * @param buffer    缓冲区
     * @param timeoutMs 超时
     * @param source    来源地址输出
     * @return 读取字节数；-2 超时；-1 错误
     */
    public static int receive(DatagramChannel channel, ByteBuffer buffer, int timeoutMs,
                              InetSocketAddress[] source) {
        if (channel == null || buffer == null) return IO_ERROR;
        try {
            SocketAddress address = channel.receive(buffer);
            if (address != null) {
                if (source != null && source.length > 0) {
                    source[0] = (InetSocketAddress) address;
                }
                return buffer.position();
            }
            if (timeoutMs <= 0) return IO_TIMEOUT;
            long deadline = System.currentTimeMillis() + timeoutMs;
            while (System.currentTimeMillis() < deadline) {
                waitFor(channel, SelectionKey.OP_READ, remaining(deadline));
                address = channel.receive(buffer);
                if (address != null) {
                    if (source != null && source.length > 0) {
                        source[0] = (InetSocketAddress) address;
                    }
                    return buffer.position();
                }
            }
            return IO_TIMEOUT;
        } catch (Exception e) {
            return IO_ERROR;
        }
    }

    /**
     * UDP 发送。
     *
     * @param channel   通道
     * @param buffer    缓冲区
     * @param target    目标地址；已连接时可传 null
     * @param timeoutMs 超时
     * @return 发送字节数；-1 错误
     */
    public static int send(DatagramChannel channel, ByteBuffer buffer, InetSocketAddress target,
                           int timeoutMs) {
        if (channel == null || buffer == null) return IO_ERROR;
        try {
            int sent = sendOnce(channel, buffer, target);
            if (sent > 0) return sent;
            long deadline = System.currentTimeMillis() + Math.max(1, timeoutMs);
            while (System.currentTimeMillis() < deadline) {
                waitFor(channel, SelectionKey.OP_WRITE, remaining(deadline));
                sent = sendOnce(channel, buffer, target);
                if (sent > 0) return sent;
            }
            return IO_ERROR;
        } catch (Exception e) {
            return IO_ERROR;
        }
    }

    /**
     * I/O 多路复用。
     *
     * @param sockets      句柄表
     * @param readIds      读集合
     * @param writeIds     写集合
     * @param timeoutMs    超时
     * @param outReadIds   就绪读集合
     * @param outWriteIds  就绪写集合
     * @return 就绪数量；-1 错误
     */
    public static int select(Map<Integer, SocketHandle> sockets, Set<Integer> readIds,
                             Set<Integer> writeIds, int timeoutMs,
                             Set<Integer> outReadIds, Set<Integer> outWriteIds) {
        if (sockets == null || readIds == null || writeIds == null
                || outReadIds == null || outWriteIds == null) {
            return IO_ERROR;
        }
        Selector selector = null;
        List<SelectionKey> keys = new ArrayList<>();
        try {
            Map<Integer, Integer> opsMap = new HashMap<>();
            for (Integer id : readIds) {
                opsMap.put(id, SelectionKey.OP_READ);
            }
            for (Integer id : writeIds) {
                opsMap.compute(id, (k, ops) -> ops == null ? SelectionKey.OP_WRITE : (ops | SelectionKey.OP_WRITE));
            }
            selector = Selector.open();
            for (Map.Entry<Integer, Integer> entry : opsMap.entrySet()) {
                SocketHandle handle = sockets.get(entry.getKey());
                if (handle == null || !handle.isOpen()) continue;
                SelectionKey key = handle.getChannel().register(selector, entry.getValue());
                key.attach(entry.getKey());
                keys.add(key);
            }
            if (keys.isEmpty()) return 0;
            int selected = timeoutMs <= 0 ? selector.selectNow() : selector.select(timeoutMs);
            if (selected > 0) {
                for (SelectionKey key : keys) {
                    if (!key.isValid()) continue;
                    Integer id = (Integer) key.attachment();
                    if (key.isReadable()) outReadIds.add(id);
                    if (key.isWritable()) outWriteIds.add(id);
                }
            }
            Set<Integer> ready = new HashSet<>(outReadIds);
            ready.addAll(outWriteIds);
            return ready.size();
        } catch (Exception e) {
            return IO_ERROR;
        } finally {
            for (SelectionKey key : keys) {
                key.cancel();
            }
            if (selector != null) {
                try {
                    selector.close();
                } catch (IOException e) {
                    // ignore
                }
            }
        }
    }

    private static int sendOnce(DatagramChannel channel, ByteBuffer buffer, InetSocketAddress target)
            throws IOException {
        if (channel.isConnected()) {
            return channel.write(buffer);
        }
        if (target == null) return IO_ERROR;
        return channel.send(buffer, target);
    }

    private static void waitFor(SelectableChannel channel, int ops, int timeoutMs) {
        if (channel == null || timeoutMs <= 0) return;
        Selector selector = null;
        SelectionKey key = null;
        try {
            selector = Selector.open();
            key = channel.register(selector, ops);
            selector.select(Math.max(1, timeoutMs));
        } catch (Exception e) {
            try {
                Thread.sleep(Math.min(2, Math.max(1, timeoutMs)));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        } finally {
            if (key != null) key.cancel();
            if (selector != null) {
                try {
                    selector.close();
                } catch (IOException e) {
                    // ignore
                }
            }
        }
    }

    private static int remaining(long deadline) {
        return (int) Math.max(1, deadline - System.currentTimeMillis());
    }
}
