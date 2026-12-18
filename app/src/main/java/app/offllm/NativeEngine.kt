package app.offllm;

fun interface TokenSink { fun emit(bytes: ByteArray) }

object NativeEngine {
    init { System.loadLibrary("offllm") }
    @JvmStatic external fun cpuInfo(): String
    @JvmStatic external fun open(path: String): Long
    @JvmStatic external fun close(handle: Long)
    @JvmStatic external fun cancel(handle: Long)
    @JvmStatic external fun resetStop(handle: Long)
    @JvmStatic external fun contextLimit(handle: Long): Int
    @JvmStatic external fun contextStats(handle: Long): IntArray
    @JvmStatic external fun generate(
        handle: Long, roles: Array<ByteArray>, content: Array<ByteArray>,
        context: Int, maxOutput: Int, temperature: Float, sink: TokenSink,
    )
}
