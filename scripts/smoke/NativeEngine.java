package app.offllm;
public final class NativeEngine {
    static { System.loadLibrary("offllm"); }
    public static native String cpuInfo();
    public static native long open(String path);
    public static native void close(long handle);
    public static native void cancel(long handle);
    public static native void resetStop(long handle);
    public static native int contextLimit(long handle);
    public static native int[] contextStats(long handle);
    public static native void generate(long handle, byte[][] roles, byte[][] prompt,
                                       int context, int limit, float temperature, TokenSink sink);
}
