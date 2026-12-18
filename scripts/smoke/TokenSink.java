package app.offllm;
@FunctionalInterface public interface TokenSink { void emit(byte[] bytes); }
