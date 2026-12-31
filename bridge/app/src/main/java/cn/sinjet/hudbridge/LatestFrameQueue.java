package cn.sinjet.hudbridge;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Iterator;

/**
 * Keeps ordinary frames in FIFO order, but coalesces replaceable HUD navigation
 * commands so a burst of AMap broadcasts cannot force the HUD to replay stale
 * turns, distances, cameras or lanes before reaching the current state.
 */
final class LatestFrameQueue {
    static final class Frame {
        final byte[] data;
        final int command;

        Frame(byte[] data, int command) {
            this.data = data;
            this.command = command;
        }
    }

    private final ArrayDeque<Frame> pending = new ArrayDeque<>();

    int offer(byte[] source) {
        byte[] copy = Arrays.copyOf(source, source.length);
        int command = commandOf(copy);
        int removed = 0;
        if (isNavigationStop(copy)) {
            removed = removeNavigationFrames();
        } else if (isReplaceableNavigationCommand(command)) {
            removed = removeCommand(command);
        }
        pending.offer(new Frame(copy, command));
        return removed;
    }

    Frame poll() {
        return pending.poll();
    }

    int size() {
        return pending.size();
    }

    void clear() {
        pending.clear();
    }

    private int removeCommand(int command) {
        int removed = 0;
        for (Iterator<Frame> it = pending.iterator(); it.hasNext();) {
            Frame old=it.next();
            // A reroute can queue STOP then START before the previous write
            // completes. Preserve the STOP boundary so old HUD graphics clear.
            if (old.command == command && !isNavigationStop(old.data)) {
                it.remove();
                removed++;
            }
        }
        return removed;
    }

    private int removeNavigationFrames() {
        int removed = 0;
        for (Iterator<Frame> it = pending.iterator(); it.hasNext();) {
            if (isReplaceableNavigationCommand(it.next().command)) {
                it.remove();
                removed++;
            }
        }
        return removed;
    }

    private static int commandOf(byte[] frame) {
        if (frame.length < 6 || (frame[0] & 0xFF) != 0xFF || (frame[1] & 0xFF) != 0x55) {
            return -1;
        }
        int major=frame[3]&255, cmd=frame[4]&255;
        if (major==0x34) return 0x3400|cmd;
        if (major!=1) return -1;
        if (cmd==0xe2 && frame.length>=9 && frame[5]==2) return 0xe200|(frame[6]&255);
        return cmd;
    }

    private static boolean isNavigationStop(byte[] frame) {
        return commandOf(frame) == 0xE0 && frame.length > 5 && frame[5] == 0;
    }

    private static boolean isReplaceableNavigationCommand(int command) {
        switch (command) {
            case 0x3431: // route strip
            case 0x3434: // one pending short notice
            case 0xe200: case 0xe201: case 0xe202:
            case 0x00: // turn and segment distance
            case 0x01: // speed limit
            case 0x02: // remaining route information
            case 0x05: // next road name
            case 0x10: // legacy camera
            case 0x11: // simple lanes
            case 0x12: // V1 lanes
            case 0x13: // extended camera
            case 0x15: // V2 lanes
            case 0xE0: // navigation running state
                return true;
            default:
                return false;
        }
    }
}
