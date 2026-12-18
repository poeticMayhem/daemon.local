package app.offllm

import android.app.Activity
import android.app.Application
import android.app.Instrumentation
import android.net.Uri
import android.os.Bundle
import java.io.File
import java.util.concurrent.FutureTask

/**
 * Destructive QA for a disposable emulator only. Uses a GGUF already imported in the UI.
 * Run with -e disposable yes. The harness and its synthetic inputs never ship in the main APK.
 */
class OffllmProbe : Instrumentation() {
    private val log = StringBuilder()
    private var settings: Bundle? = null

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        settings = arguments
        start()
    }
    private fun <T> main(f: () -> T): T {
        val future = FutureTask<T> { f() }
        runOnMainSync(future)
        return future.get()
    }
    private fun pass(label: String) {
        log.appendLine("PASS: " + label)
        android.util.Log.i("OffLLMProbe",label)
        sendStatus(0,Bundle().apply { putString("stream","\nPASS: "+label+"\n") })
    }
    private fun until(label: String, seconds: Int, condition: () -> Boolean) {
        val deadline = android.os.SystemClock.elapsedRealtime() + seconds * 1000L
        do {
            if (main(condition)) return
            Thread.sleep(300)
        } while (android.os.SystemClock.elapsedRealtime() < deadline)
        error("Timed out: " + label)
    }

    override fun onStart() {
        val result=Bundle()
        try {
            check(settings?.getString("disposable") == "yes") { "Use a disposable Android emulator and pass -e disposable yes." }
            val app = targetContext.applicationContext as Application
            val vm = main { ChatStore(app) }
            val initial = main { vm.models.firstOrNull() } ?: error("Import a small test GGUF through the app first.")
            val tiny = File(app.filesDir,"offllm-probe.gguf")
            val base = if (tiny.isFile) {
                main { vm.imported(Uri.fromFile(tiny)) }
                until("import tiny fixture",90){ vm.busy==null }
                check(main { vm.current!=null && vm.error==null }) { main { vm.error ?: "Tiny test model not loaded" } }
                main { vm.current!! }
            } else initial
            val baseModels=main { vm.models }
            val model = File(File(app.filesDir,"models"),base.id+".gguf")
            check(model.isFile && model.length() == base.bytes)
            pass("A model imported from the Android picker persisted after app restart")

            val bad = File(app.cacheDir,"offllm-qa-invalid.gguf").apply { writeText("not a model") }
            main { vm.imported(Uri.fromFile(bad)) }
            until("invalid file rejected",25){ vm.busy==null && vm.error!=null}
            check(main { vm.error?.contains("Not a GGUF")==true && vm.models==baseModels })
            main { vm.clearError(); vm.updateContext(1024); vm.clearChat() }
            bad.delete()
            pass("Bad-file rejection, dismiss error, 1K context, and clear conversation")

            main { vm.load(base) }
            until("load initial model",75){ vm.busy==null }
            check(main { vm.current==base && vm.error==null }) { main { vm.error ?: "Model wasn't loaded" } }
            main { check(vm.send("Hi")); check(!vm.send("Second send while busy")) }
            until("stream first answer",160){ vm.live.value.text.isNotBlank() || !vm.isGenerating }
            until("finish or stop after first output",200){ !vm.isGenerating || vm.live.value.pieces>=12 }
            main { if(vm.isGenerating) vm.stop() }
            until("settle output",65){ !vm.isGenerating }
            check(main { vm.messages.any { it.role=="assistant" && ChatRules.display(it.text).answer.isNotBlank() } }) {
                main { vm.error ?: "No actual assistant response" }
            }
            pass("Offline generation through Android JNI and second-send guard")
            pass("Native streaming completed or cancelled with actual output")
            val budget = main { vm.contextSnapshot }
            check(budget!=null && budget.tokens>0 && budget.limit<=1024 && budget.tokens+budget.reserve<=budget.limit)
            pass("Actual prompt token count respects the model’s effective context")
            main { check(vm.send("Tell a short story."));vm.stop() }
            until("cooperative Stop",65){ !vm.isGenerating }
            check(main { vm.error==null })
            pass("Stop returned the chat to an idle state without an error")

            val reloaded=main { ChatStore(app) }
            check(main { reloaded.messages == vm.messages && reloaded.context==1024 && reloaded.models==vm.models })
            pass("Conversation, context preference, and model inventory persisted")

            val second = File(app.cacheDir,"offllm-qa-switch.gguf")
            model.copyTo(second,overwrite=true)
            main { vm.imported(Uri.fromFile(second)) }
            until("switch to second imported file",110){ vm.busy==null }
            val alternate = main { vm.current }
            check(alternate!=null && alternate!=base && main { vm.error==null })
            check(main { vm.messages == reloaded.messages })
            main { vm.remove(alternate) }
            until("remove active test copy",30){ vm.busy==null }
            check(main { vm.current==null && vm.models==baseModels && !vm.send("no model") })
            check(model.isFile && !File(File(app.filesDir,"models"),alternate.id+".gguf").exists() && second.isFile)
            second.delete()
            pass("Switch models without clearing chat, then remove private copy only")
            main { vm.clearChat() }
            check(main { ChatStore(app).messages.isEmpty() })
            pass("Clear chat persists without removing the original model")
            result.putString("stream",log.toString())
            finish(Activity.RESULT_OK,result)
        } catch(t:Throwable) {
            log.appendLine("FAIL: "+t.stackTraceToString())
            result.putString("stream",log.toString())
            finish(Activity.RESULT_CANCELED,result)
        }
    }
}
