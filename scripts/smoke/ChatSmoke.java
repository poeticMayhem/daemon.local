package app.offllm;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
public final class ChatSmoke {
    private static byte[] u(String value) { return value.getBytes(StandardCharsets.UTF_8); }
    public static void main(String[] args) {
        if (args.length != 1) throw new IllegalArgumentException("Provide a local GGUF file");
        long h = NativeEngine.open(args[0]);
        if(h==0) throw new AssertionError("No model handle");
        try {
            var roles = new byte[][] {u("system"),u("user")};
            var text = new byte[][] {u("Give brief and factual answers."),u("What is 2 + 2? Answer in one sentence.")};
            NativeEngine.resetStop(h);
            var transcript = new ByteArrayOutputStream();
            NativeEngine.generate(h,roles,text,1024,288,0.55f,transcript::writeBytes);
            var answer=transcript.toString(StandardCharsets.UTF_8);
            if(answer.isBlank()) throw new AssertionError("Model did not emit tokens");
            System.out.println("GGUF_STREAM_OK: "+answer);
            int[] budget=NativeEngine.contextStats(h);
            int trainer=NativeEngine.contextLimit(h);
            int cap=trainer>0?Math.min(trainer,1024):1024;
            if(budget.length!=4 || budget[0]<=0 || budget[1]!=cap || budget[0]+budget[3]>budget[1])
                throw new AssertionError("Bad context accounting: "+java.util.Arrays.toString(budget));
            System.out.printf("CONTEXT_OK: %d prompt / %d window (reserve %d)%n",budget[0],budget[1],budget[3]);
            NativeEngine.resetStop(h);
            NativeEngine.generate(h,
                new byte[][]{u("system"),u("user"),u("assistant"),u("user")},
                new byte[][]{u("Be concise."),u("old filler ".repeat(1600)),u("noted"),u("Hello")},
                1024,64,0.55f,bytes->NativeEngine.cancel(h));
            var trimmed=NativeEngine.contextStats(h);
            if(trimmed[2]!=2) throw new AssertionError("Did not remove the oversize old turn: "+java.util.Arrays.toString(trimmed));
            System.out.println("TRIMMING_OK: dropped two old messages, kept latest prompt");

            NativeEngine.resetStop(h);
            int[] count={0};
            NativeEngine.generate(h,roles,text,1024,128,0.55f,bytes->{ if(++count[0]==2) NativeEngine.cancel(h); });
            if(count[0]<1 || count[0]>2) throw new AssertionError("Cancellation didn't stop further tokens: "+count[0]);
            System.out.println("GGUF_CANCEL_OK: "+count[0]+" token callbacks");
            NativeEngine.resetStop(h);
            var greedy = new ByteArrayOutputStream();
            NativeEngine.generate(h,roles,text,1024,16,0.0f,greedy::writeBytes);
            if(greedy.size()==0) throw new AssertionError("Greedy sampling produced no tokens");
            System.out.println("GREEDY_OK: "+greedy.size()+" bytes");
        } finally { NativeEngine.close(h); }
    }
}
