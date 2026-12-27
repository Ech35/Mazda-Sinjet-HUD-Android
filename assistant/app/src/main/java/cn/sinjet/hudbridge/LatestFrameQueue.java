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
            if (it.next().command == command) {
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
        // Latest-state coalescing belongs only to HUD navigation channel 0x01.
        // Vehicle control channel 0x03 reuses command numbers such as 0x00 and
        // 0x02; treating those as navigation would silently discard handshake
        // or page-selection packets.
        if ((frame[3] & 0xFF) != 0x01) return -1;
        return frame[4] & 0xFF;
    }

    private static boolean isNavigationStop(byte[] frame) {
        return commandOf(frame) == 0xE0 && frame.length > 5 && frame[5] == 0;
    }

    private static boolean isReplaceableNavigationCommand(int command) {
        switch (command) {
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
