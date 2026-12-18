package app.offllm

import android.os.Bundle
import android.animation.ValueAnimator
import androidx.activity.SystemBarStyle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val Ink=Color(0xFF080808)
private val Surface=Color(0xFF171717)
private val Raised=Color(0xFF262626)
private val Border=Color(0xFF404040)
private val SilverAccent=Color(0xFFE4E4E4)
private val Paper=Color(0xFFF5F5F5)
private val Muted=Color(0xFFBEBEBE)
private val AlertInk=Color(0xFFDEDEDE)
private val Mono=FontFamily.Monospace
private val Corners=RoundedCornerShape(22.dp)

class MainActivity : ComponentActivity() {
    private val model by viewModels<ChatStore>()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.rgb(8, 8, 8)),
        )
        setContent {
            MaterialTheme(colorScheme=darkColorScheme(primary=SilverAccent,onPrimary=Ink,background=Ink,onBackground=Paper,
                surface=Surface,onSurface=Paper,surfaceVariant=Raised,onSurfaceVariant=Muted,error=AlertInk,outline=Border,
                primaryContainer=Raised,onPrimaryContainer=Paper,secondary=Muted,onSecondary=Ink,
                secondaryContainer=Raised,onSecondaryContainer=Paper,tertiary=Muted,onTertiary=Ink,
                tertiaryContainer=Raised,onTertiaryContainer=Paper,surfaceTint=SilverAccent,
                inversePrimary=Border,inverseSurface=Paper,inverseOnSurface=Ink,errorContainer=Raised,onError=Ink,onErrorContainer=Paper,
                surfaceContainerLowest=Ink,surfaceContainerLow=Surface,surfaceContainer=Surface,
                surfaceContainerHigh=Raised,surfaceContainerHighest=Raised,outlineVariant=Border)) {
                androidx.compose.material3.Surface(color=Ink,contentColor=Paper) { OffChat(model) }
            }
        }
    }
}
@Composable private fun Mark(mod: Modifier = Modifier, tone: Color = Ink) {
    Canvas(mod) {
        val w=size.width; val h=size.height
        for (x in listOf(.14f,.41f)) {
            val p=Path().apply { moveTo(w*x,h*.74f); lineTo(w*(x+.30f),h*.27f); lineTo(w*(x+.46f),h*.27f)
                lineTo(w*(x+.16f),h*.74f); close() }
            drawPath(p,tone)
        }
    }
}
@Composable private fun Flag(s:String, color:Color=SilverAccent) {
    Row(Modifier.clip(CircleShape).background(color.copy(alpha=.11f)).padding(horizontal=10.dp,vertical=5.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(6.dp).background(color,CircleShape))
        Text(s,color=color,fontFamily=Mono,fontSize=10.sp,letterSpacing=1.0.sp,fontWeight=FontWeight.Medium)
    }
}
@Composable private fun OffChat(vm:ChatStore) {
    var sheet by rememberSaveable { mutableStateOf(false) }
    var clear by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf("") }
    val live by vm.live.collectAsState()
    val focus=LocalFocusManager.current
    val showModels={ focus.clearFocus();sheet=true }
    val picker=rememberLauncherForActivityResult(OpenDocument()) { if(it!=null) vm.imported(it) }
    val openFile={ picker.launch(arrayOf("*/*")) }
    val chat=rememberLazyListState()
    val clipboard=LocalClipboardManager.current
    val submit={ if(vm.send(draft)) { draft="";focus.clearFocus() } }
    val active=vm.current
    val busy=vm.busy
    val visibleCount=vm.messages.size + if(vm.isGenerating) 1 else 0
    val motion=remember { ValueAnimator.areAnimatorsEnabled() }
    var opening by rememberSaveable { mutableStateOf(motion && visibleCount==0) }
    var drawn by rememberSaveable { mutableStateOf(!opening) }
    LaunchedEffect(Unit) {
        drawn=true
        if(opening){delay(1280);opening=false}
    }
    val arrival=animateFloatAsState(if(drawn) 1f else 0f,tween(if(motion)1280 else 0,easing=FastOutSlowInEasing),label="glyph formation")
    val controls=animateFloatAsState(if(opening) 0f else 1f,tween(if(motion)320 else 0),label="opening handoff")
    val scene=animateFloatAsState(if(visibleCount==0 && draft.isBlank()) 1f else 0f,tween(if(motion)360 else 0),label="sky fade")
    LaunchedEffect(visibleCount, live.text.length / 48) {
        val last=chat.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        if (visibleCount>0 && last>=visibleCount-2) {
            chat.scrollToItem(visibleCount-1)
            val info=chat.layoutInfo
            val end=info.visibleItemsInfo.lastOrNull()
            if(end!=null && end.index==visibleCount-1){
                val spill=end.offset+end.size-info.viewportEndOffset
                if(spill>0) chat.scrollBy(spill.toFloat())
            }
        }
    }
    Box(Modifier.fillMaxSize().background(Ink),contentAlignment=Alignment.Center) {
    if(scene.value>.002f) GlyphSky(Modifier.matchParentSize().alpha(scene.value),arrival,visibleCount==0 && draft.isBlank() && !sheet && !clear,opening)
    if(opening) Box(Modifier.fillMaxSize().safeDrawingPadding().padding(bottom=48.dp),contentAlignment=Alignment.BottomCenter) {
        OpeningWordmark(Modifier.widthIn(max=440.dp).fillMaxWidth().height(54.dp),arrival)
    }
    Column(Modifier.widthIn(max=670.dp).fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal=20.dp).alpha(controls.value)) {
        Row(Modifier.fillMaxWidth().padding(top=11.dp,bottom=13.dp),verticalAlignment=Alignment.CenterVertically) {
            Box(Modifier.size(39.dp).background(SilverAccent,RoundedCornerShape(12.dp)),contentAlignment=Alignment.Center) {
                Mark(Modifier.size(29.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Dæmon.Local",fontSize=23.sp,letterSpacing=(-1.1).sp,fontWeight=FontWeight.Bold,lineHeight=23.sp)
                Text("LOCAL MODEL RUNNER",fontSize=8.sp,color=Muted,fontFamily=Mono,letterSpacing=1.35.sp)
            }
            Flag("ON DEVICE")
            Spacer(Modifier.width(9.dp))
            Box(Modifier.size(43.dp).clip(RoundedCornerShape(15.dp)).border(1.dp,Border,RoundedCornerShape(15.dp))
                .clickable(enabled=!vm.isGenerating && vm.messages.isNotEmpty(),role=Role.Button){clear=true}
                .semantics{contentDescription="Clear conversation"},contentAlignment=Alignment.Center) {
                Text("+",fontSize=25.sp,color=if(vm.messages.isEmpty()) Muted else SilverAccent,lineHeight=26.sp)
            }
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(Surface)
            .border(1.dp,Border,RoundedCornerShape(15.dp)).clickable(onClick=showModels).padding(horizontal=13.dp,vertical=9.dp),
            verticalAlignment=Alignment.CenterVertically) {
            Box(Modifier.size(30.dp).background(Raised,RoundedCornerShape(9.dp)),contentAlignment=Alignment.Center) { Mark(Modifier.size(20.dp),SilverAccent) }
            Crossfade(active,modifier=Modifier.weight(1f).padding(horizontal=10.dp),
                animationSpec=tween(220),label="model status") { selected ->
                Column {
                    Text(selected?.label ?: "Choose a local model",fontSize=13.sp,fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis)
                    Text(if(selected==null) "Import a GGUF to get started" else "GGUF  /  CPU  /  ${shortContext(vm.effectiveContext)} CONTEXT",fontFamily=Mono,color=Muted,fontSize=9.sp)
                }
            }
            Text("Models  ›",fontSize=12.sp,color=SilverAccent,fontWeight=FontWeight.Medium)
        }
        if(active!=null) ContextRail(vm.contextSnapshot,vm.effectiveContext,showModels)
        AnimatedVisibility(busy != null) {
            Row(Modifier.fillMaxWidth().padding(vertical=9.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                SignalDots(Modifier.size(width=24.dp,height=14.dp))
                Text(busy ?: "",fontSize=12.sp,color=SilverAccent,maxLines=1,overflow=TextOverflow.Ellipsis)
            }
        }
        val problem=vm.error
        AnimatedVisibility(problem!=null) {
            Row(Modifier.fillMaxWidth().padding(top=7.dp).background(AlertInk.copy(alpha=.10f),RoundedCornerShape(12.dp)).padding(10.dp),
                verticalAlignment=Alignment.CenterVertically) {
                Text(problem ?: "",Modifier.weight(1f),fontSize=12.sp,color=AlertInk,lineHeight=16.sp)
                TextButton(onClick=vm::clearError) { Text("Dismiss",fontSize=11.sp,color=AlertInk) }
            }
        }
        if (visibleCount==0) {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(),verticalArrangement=Arrangement.Bottom) {
                item { FirstRun(active!=null,busy==null,showModels,{draft=it}) }
            }
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(),state=chat,
                contentPadding=PaddingValues(top=16.dp,bottom=15.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
                items(vm.messages) { item -> Message(item,false) {clipboard.setText(AnnotatedString(ChatRules.display(item.text).answer))} }
                if (vm.isGenerating) item { Message(Entry("assistant",live.text),true) {} }
            }
        }
        if (vm.firstMs != null || vm.speed != null) {
            val rate=vm.speed?.let { "$it tok/s" }
            val first=vm.firstMs?.let { "${it} ms to first token" }
            Text(listOfNotNull(rate,first).joinToString("   ·   "),color=Muted,fontFamily=Mono,fontSize=9.sp,
                modifier=Modifier.padding(bottom=7.dp,start=3.dp))
        }
        Row(Modifier.fillMaxWidth().clip(Corners).background(Surface).border(1.dp,Border,Corners).padding(6.dp),
            verticalAlignment=Alignment.CenterVertically) {
            TextField(draft,{ draft=it.take(24000) },Modifier.weight(1f),minLines=1,maxLines=5, enabled=!vm.isGenerating && active!=null && busy==null,
                placeholder={ Text(if(active==null) "Import a model to start" else "Ask your local model…",fontSize=14.sp,color=Muted) },
                textStyle=LocalTextStyle.current.copy(fontSize=14.sp,color=Paper),
                colors=TextFieldDefaults.colors(focusedContainerColor=Color.Transparent,unfocusedContainerColor=Color.Transparent,
                    disabledContainerColor=Color.Transparent,focusedIndicatorColor=Color.Transparent,unfocusedIndicatorColor=Color.Transparent,
                    disabledIndicatorColor=Color.Transparent, cursorColor=SilverAccent),
                keyboardOptions=KeyboardOptions(imeAction=ImeAction.Send),keyboardActions=KeyboardActions(onSend={submit()}))
            val canTap=if(vm.isGenerating) !vm.stopping else busy==null && (active==null || draft.isNotBlank())
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(15.dp)).background(if(canTap) SilverAccent else Raised)
                .clickable(enabled=canTap,role=Role.Button){if(vm.isGenerating) vm.stop() else if(active==null) showModels() else submit()}
                .semantics{contentDescription=if(vm.isGenerating) "Stop generation" else if(active==null) "Choose model" else "Send prompt"},
                contentAlignment=Alignment.Center) {
                Text(if(vm.isGenerating) "■" else "↑",color=if(canTap) Ink else Muted,fontSize=if(vm.isGenerating) 15.sp else 24.sp)
            }
        }
        Text("NO ACCOUNT   /   NO CLOUD   /   JUST YOUR PHONE",fontSize=8.sp,letterSpacing=1.sp,fontFamily=Mono,color=Muted,
            modifier=Modifier.align(Alignment.CenterHorizontally).padding(vertical=9.dp))
    }
    }
    if (sheet) Models(vm,{sheet=false},openFile)
    if (clear) AlertDialog(onDismissRequest={clear=false},title={Text("Clear this conversation?")},text={Text("Your imported models stay on the phone.")},
        confirmButton={TextButton(onClick={vm.clearChat();clear=false}){Text("Clear chat")}},
        dismissButton={TextButton(onClick={clear=false}){Text("Keep it")}})
}
private fun shortContext(tokens:Int): String =
    if(tokens>=1024 && tokens%1024==0) "${tokens/1024}K" else tokens.toString()

@Composable private fun ContextRail(snapshot:ContextSnapshot?,capacity:Int,open:()->Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick=open)
        .padding(horizontal=5.dp,vertical=8.dp), verticalAlignment=Alignment.CenterVertically) {
        val caption=if(snapshot==null) "${shortContext(capacity)} window  ·  no runs yet"
            else "${snapshot.tokens} / ${snapshot.limit} prompt tokens"
        Text(caption,color=Muted,fontFamily=Mono,fontSize=9.sp,modifier=Modifier.weight(1f))
        if(snapshot!=null && snapshot.dropped>0) Text("${snapshot.dropped} older messages skipped",color=AlertInk,fontSize=9.sp)
        else Text("Context ›",color=SilverAccent,fontFamily=Mono,fontSize=9.sp)
    }
    if(snapshot!=null){
        val usage=(snapshot.tokens.toFloat()/snapshot.limit.coerceAtLeast(1)).coerceIn(0f,1f)
        Row(Modifier.fillMaxWidth().padding(horizontal=5.dp),horizontalArrangement=Arrangement.spacedBy(3.dp)){
            repeat(22) { i ->
                Box(Modifier.weight(1f).height(2.dp).background(if((i+1)/22f<=usage) SilverAccent else Border,CircleShape))
            }
        }
    }
}

@Composable private fun FirstRun(ready:Boolean,free:Boolean,models:()->Unit,pick:(String)->Unit) {
    Column(Modifier.fillMaxWidth().padding(start=4.dp,end=4.dp,top=67.dp,bottom=19.dp),horizontalAlignment=Alignment.Start) {
        Text(if(ready) "LOCAL SESSION / READY" else "LOCAL SESSION / 00",fontSize=10.sp,fontFamily=Mono,letterSpacing=1.8.sp,color=SilverAccent)
        Spacer(Modifier.height(8.dp))
        Text(if(ready) "Your move." else "No signal.\nStill thinking.",fontSize=37.sp,fontWeight=FontWeight.SemiBold,
            lineHeight=37.sp,letterSpacing=(-1.65).sp,color=Paper)
        Spacer(Modifier.height(8.dp))
        Text(if(ready) "The model is loaded on this device." else "Load a GGUF. The conversation stays here.",color=Muted,fontSize=13.sp,lineHeight=18.sp)
        if(!ready) {
            Spacer(Modifier.height(12.dp))
            Button(onClick=models,enabled=free,colors=ButtonDefaults.buttonColors(containerColor=SilverAccent,contentColor=Ink),
                shape=RoundedCornerShape(13.dp),contentPadding=PaddingValues(horizontal=14.dp,vertical=7.dp)) {
                Text("Set up a model  ↗",fontSize=12.sp,fontWeight=FontWeight.Bold)
            }
        } else {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                AssistChip(onClick={pick("Explain how a plane stays in the air in two sentences.")},label={Text("Explain an idea",fontSize=10.sp)})
                AssistChip(onClick={pick("Make a short checklist for packing for a weekend trip.")},label={Text("Make a checklist",fontSize=10.sp)})
            }
        }
    }
}
@Composable private fun Message(entry:Entry, streaming:Boolean,copy:()->Unit) {
    val user=entry.role=="user"
    val display=if(user) ChatRules.DisplayText(entry.text,null) else ChatRules.display(entry.text)
    var showReason by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(),horizontalAlignment=if(user) Alignment.End else Alignment.Start) {
        Row(Modifier.padding(bottom=5.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)) {
            Text(if(user) "YOU" else "DÆMON.LOCAL",fontFamily=Mono,fontSize=9.sp,letterSpacing=.9.sp,color=if(user) Muted else SilverAccent)
            if(streaming) SignalDots(Modifier.size(width=21.dp,height=10.dp))
        }
        Column(Modifier.widthIn(max=520.dp).clip(RoundedCornerShape(17.dp)).background(if(user) Raised else Surface)
            .padding(horizontal=13.dp,vertical=11.dp)) {
            val reason=display.reasoning
            if(reason!=null) {
                Text(if(showReason) " ▾   Model notes" else if(streaming && display.reasoningOpen) " ▸   Reasoning on device…" else " ▸   Model notes",
                    color=SilverAccent,fontFamily=Mono,fontSize=10.sp, modifier=Modifier.clip(RoundedCornerShape(8.dp))
                        .clickable(role=Role.Button){showReason=!showReason}.padding(vertical=5.dp))
                AnimatedVisibility(showReason && reason.isNotBlank(),
                    enter=fadeIn(tween(150))+expandVertically(tween(240)),
                    exit=fadeOut(tween(120))+shrinkVertically(tween(200))) {
                    Text(reason,color=Muted,fontSize=13.sp,lineHeight=19.sp,modifier=Modifier.padding(bottom=7.dp))
                }
            }
            val answer=display.answer.ifBlank {
                when {
                    streaming && reason!=null -> ""
                    streaming -> "Thinking on your device…"
                    reason!=null -> "No final answer before generation stopped."
                    else -> ""
                }
            }
            if(answer.isNotBlank()) Text(answer+(if(streaming && display.answer.isNotBlank()) " ▍" else ""),
                color=Paper,fontSize=14.sp,lineHeight=22.sp)
        }
        if(!streaming && !user && display.answer.isNotBlank()) Text("Copy",color=Muted,fontSize=10.sp,modifier=Modifier.clip(RoundedCornerShape(8.dp))
            .clickable(role=Role.Button,onClick=copy).padding(horizontal=10.dp,vertical=8.dp))
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun Models(vm:ChatStore, close:()->Unit, pick:()->Unit) {
    var remove by remember { mutableStateOf<Weight?>(null) }
    ModalBottomSheet(onDismissRequest=close,containerColor=Surface,contentColor=Paper,
        sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start=20.dp,end=20.dp,bottom=16.dp)) {
            Flag("PRIVATE STORAGE")
            Spacer(Modifier.height(8.dp))
            Text("Model library",fontSize=29.sp,fontWeight=FontWeight.SemiBold,letterSpacing=(-1).sp)
            Text("Import a text Instruct model in GGUF format. Start with a small Q4 model and 2K context.",color=Muted,fontSize=13.sp,lineHeight=19.sp)
            Spacer(Modifier.height(13.dp))
            Button(onClick=pick,enabled=vm.busy==null && !vm.isGenerating,shape=RoundedCornerShape(13.dp),
                colors=ButtonDefaults.buttonColors(containerColor=SilverAccent,contentColor=Ink)) {Text("＋  Import GGUF",fontWeight=FontWeight.Bold)}
            if(vm.busy!=null) Text(vm.busy!!,color=SilverAccent,fontSize=12.sp,modifier=Modifier.padding(top=6.dp))
            vm.error?.let { Text(it,color=AlertInk,fontSize=12.sp,modifier=Modifier.padding(top=6.dp)) }
            if(vm.models.isNotEmpty()) {
                LazyColumn(Modifier.heightIn(max=210.dp).fillMaxWidth().padding(top=10.dp),verticalArrangement=Arrangement.spacedBy(7.dp)) {
                    items(vm.models,key={it.id}) { w ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(Raised).padding(start=10.dp),
                            verticalAlignment=Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(w.label,fontSize=12.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                                Text(if(w==vm.current) "READY  /  "+humanSize(w.bytes) else humanSize(w.bytes),color=Muted,fontFamily=Mono,fontSize=9.sp)
                            }
                            TextButton(enabled=vm.busy==null && !vm.isGenerating,onClick={if(w!=vm.current) vm.load(w) else close()}) {
                                Text(if(w==vm.current) "Open" else "Load",fontSize=11.sp)
                            }
                            TextButton(enabled=vm.busy==null && !vm.isGenerating,onClick={remove=w}) {
                                Text("×",fontSize=19.sp,color=Muted,modifier=Modifier.semantics{contentDescription="Remove model"})
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("CONTEXT WINDOW",fontSize=10.sp,fontFamily=Mono,letterSpacing=1.15.sp,color=Muted)
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                for(n in listOf(1024,2048,4096,8192,16384)) FilterChip(selected=vm.context==n,onClick={vm.updateContext(n)},enabled=!vm.isGenerating,
                    label={Text("${n/1024}K",fontSize=11.sp)})
            }
            val stats=vm.contextSnapshot
            if(vm.current!=null && vm.effectiveContext<vm.context) Text("Model limit: ${shortContext(vm.effectiveContext)} tokens.",color=AlertInk,fontSize=11.sp)
            if(stats!=null) Text("Last run: ${stats.tokens} prompt tokens. ${stats.reserve} reserved for the reply. ${stats.dropped} older messages skipped.",
                fontSize=11.sp,color=Muted,lineHeight=16.sp)
            Text(if(vm.context>4096) "Experimental. A larger window costs RAM and takes longer to process. Return to 2K if the phone struggles."
                else "2K is a safe starting point. Longer contexts use more memory.",fontSize=11.sp,color=Muted,lineHeight=16.sp)
        }
    }
    val target=remove
    if(target!=null) AlertDialog(onDismissRequest={remove=null},title={Text("Remove model?")},
        text={Text("This deletes the app’s private copy, not the original file.")},confirmButton={TextButton(onClick={vm.remove(target);remove=null}){Text("Remove")}},
        dismissButton={TextButton(onClick={remove=null}){Text("Keep it")}})
}
private fun humanSize(bytes:Long) = if(bytes>=1_000_000_000L) String.format(java.util.Locale.US,"%.2f GB",bytes/1e9)
    else String.format(java.util.Locale.US,"%.0f MB",bytes/1e6)
