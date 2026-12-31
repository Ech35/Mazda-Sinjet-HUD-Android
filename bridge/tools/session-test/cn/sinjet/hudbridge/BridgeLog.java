package cn.sinjet.hudbridge;
final class BridgeLog {static void i(Object...o){} static void e(Object ctx,String msg,Throwable error){throw new AssertionError(msg,error);}}
