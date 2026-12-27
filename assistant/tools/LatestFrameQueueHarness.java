package cn.sinjet.hudbridge;

public final class LatestFrameQueueHarness {
    private static byte[] frame(int command, int value) {
        return new byte[]{(byte) 0xFF, 0x55, 0x03, 0x01,
                (byte) command, (byte) value, (byte) (0x04 + command + value)};
    }

    private static byte[] vehicleFrame(int command, int value) {
        return new byte[]{(byte) 0xFF, 0x55, 0x03, 0x03,
                (byte) command, (byte) value, (byte) (0x06 + command + value)};
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        LatestFrameQueue queue = new LatestFrameQueue();
        require(queue.offer(frame(0x00, 10)) == 0, "first turn should enqueue");
        require(queue.offer(frame(0x00, 20)) == 1, "new turn should replace stale turn");
        require(queue.size() == 1, "only latest turn should remain");
        require((queue.poll().data[5] & 0xFF) == 20, "latest turn payload should win");

        queue.offer(frame(0x13, 1));
        queue.offer(frame(0x10, 2));
        queue.offer(frame(0x13, 3));
        require(queue.size() == 2, "legacy and extended camera commands are independent");
        require(queue.poll().command == 0x10, "unreplaced camera command should keep FIFO order");
        require((queue.poll().data[5] & 0xFF) == 3, "extended camera should keep latest value");

        queue.offer(frame(0x30, 1));
        queue.offer(frame(0x05, 2));
        queue.offer(frame(0x00, 3));
        require(queue.offer(frame(0xE0, 0)) == 2, "navigation stop should purge stale nav frames");
        require(queue.size() == 2, "non-navigation frame and stop should remain");
        require(queue.poll().command == 0x30, "ordinary frame should retain FIFO order");
        require(queue.poll().command == 0xE0, "navigation stop should follow ordinary frame");

        queue.offer(frame(0x30, 4));
        queue.offer(frame(0x30, 5));
        require(queue.size() == 2, "ordinary frames must not be coalesced");

        queue.clear();
        queue.offer(vehicleFrame(0x00, 1));
        queue.offer(frame(0x00, 20));
        queue.offer(vehicleFrame(0x02, 0));
        queue.offer(frame(0x00, 30));
        require(queue.size() == 3,
                "vehicle handshake frames must survive navigation latest-state replacement");
        require((queue.poll().data[3] & 0xFF) == 0x03, "vehicle init must remain first");
        require((queue.poll().data[3] & 0xFF) == 0x03, "vehicle ECU connect must remain second");
        LatestFrameQueue.Frame newestTurn = queue.poll();
        require(newestTurn.command == 0x00 && (newestTurn.data[5] & 0xFF) == 30,
                "only navigation channel should coalesce");
        System.out.println("Latest-state navigation queue: PASS");
    }
}
