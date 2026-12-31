package com.lin0721.linmusic.feature.player.ui

import androidx.compose.animation.animateColorAsState
import com.lin0721.linmusic.core.plugin.LayoutColor
import com.lin0721.linmusic.core.plugin.LayoutCoverColors
import com.lin0721.linmusic.core.plugin.resolve
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color as AndroidColor
import android.os.SystemClock
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.lin0721.linmusic.core.ui.theme.COVER_PALETTE_SIZE
import com.lin0721.linmusic.core.ui.theme.LocalUiMotion
import com.lin0721.linmusic.core.ui.theme.MelodiaColors
import com.lin0721.linmusic.core.ui.theme.uiTween
import androidx.compose.material3.MaterialTheme
import kotlinx.coroutines.delay
import kotlinx.serialization.json.*
import kotlin.math.abs

// 画布 state 里与歌曲相关的字段来源（API 1.12 起）；在播放页根部提供，没有时只传基础字段
class PluginCanvasInfo(
    val trackId: String,
    val durationMs: Long,
    val coverUrl: String,
    val palette: List<Color>,
    val isPlaying: Boolean,
    val positionProvider: () -> Long
)

val LocalPluginCanvasInfo = compositionLocalOf<PluginCanvasInfo?> { null }

@Composable
fun rememberPluginCanvasInfo(
    trackId: String,
    durationMs: Long,
    coverUrl: String,
    palette: List<Color>,
    isPlaying: Boolean,
    positionProvider: () -> Long
): PluginCanvasInfo {
    val latestProvider by rememberUpdatedState(positionProvider)
    return remember(trackId, durationMs, coverUrl, palette, isPlaying) {
        PluginCanvasInfo(trackId, durationMs, coverUrl, palette, isPlaying) { latestProvider() }
    }
}

// 宿主每秒同步一次进度；拖动超过该误差视为跳转，立即同步
private const val POSITION_SYNC_MS = 1000L
private const val POSITION_POLL_MS = 250L
private const val SEEK_TOLERANCE_MS = 600L

// ---------------------------------------------------------------------------
// 3.5.35 B：画布 state JSON 按内容 key 复用 + 过渡期节流下发
// 旧实现把 buildJsonObject{}.toString() 直接写在组合体里且读取了播放进度：播放中每秒重组、
// 颜色 800ms 过渡期逐帧重建字符串、逐帧比较、逐帧 evaluateJavascript。现在组合期只重算
// 输入 key（全为值类型，比较零成本），JSON 只在 key 变化且距上次下发 ≥250ms 时重建并下发
// 一次，过渡期中间帧合并到下一次下发（下发内容始终为最新输入），内置路径（无第三方插件
// 时不创建本组件）不受影响。
// ---------------------------------------------------------------------------
private const val CANVAS_STATE_MIN_INTERVAL_MS = 250L

// 画布 state 的全部输入（值类型 + 内容比较的 Map/List/数据类），构成复用 key
internal data class CanvasStateInputs(
    val widthPx: Int,
    val heightPx: Int,
    val density: Float,
    val dark: Boolean,
    val motion: Boolean,
    val visible: Boolean,
    val playing: Boolean,
    val base: Color,
    val colors: Map<String, Color>,
    val palette: List<Color>,
    val extended: Boolean,
    val wantsCover: Boolean,
    val cover: CanvasCoverImage?,
    val trackId: String?,
    val durationMs: Long,
    val positionMs: Long
)

// 纯函数：由输入构建 state JSON（与旧内联 buildJsonObject 字段与顺序完全一致）
internal fun buildCanvasStateJson(inputs: CanvasStateInputs): String {
    return buildJsonObject {
        put("version", 1)
        put("width", inputs.widthPx / inputs.density)
        put("height", inputs.heightPx / inputs.density)
        put("pixelRatio", inputs.density.coerceAtMost(1.5f))
        put("theme", if (inputs.dark) "dark" else "light")
        put("coverColor", "#%06X".format(inputs.base.toArgb() and 0xFFFFFF))
        put("colors", buildJsonObject {
            inputs.colors.forEach { (name, color) -> put(name, "#%06X".format(color.toArgb() and 0xFFFFFF)) }
        })
        put("playing", inputs.playing)
        put("motion", inputs.motion)
        put("visible", inputs.visible)
        if (inputs.extended) {
            put("palette", buildJsonArray { inputs.palette.forEach { add("#%06X".format(it.toArgb() and 0xFFFFFF)) } })
            if (inputs.wantsCover) {
                val image = inputs.cover
                put("cover", if (image == null) JsonNull else buildJsonObject {
                    put("src", image.src)
                    put("width", image.width)
                    put("height", image.height)
                })
            }
            if (inputs.trackId != null) {
                put("positionMs", inputs.positionMs)
                put("durationMs", inputs.durationMs.coerceAtLeast(0L))
                put("trackId", inputs.trackId)
            }
        }
    }.toString()
}

// 纯函数：距上次下发的节流窗口剩余等待（≥0；时钟回拨按满窗口处理），供单测断言
internal fun canvasStateEmitDelayMs(lastEmitAtMs: Long, nowMs: Long): Long =
    (CANVAS_STATE_MIN_INTERVAL_MS - (nowMs - lastEmitAtMs)).coerceIn(0L, CANVAS_STATE_MIN_INTERVAL_MS)

// 插件 Canvas 2D 背景：受限 WebView，无网络、无原生桥接、不接收触摸
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PluginCanvasBackdrop(
    script: String,
    base: Color,
    playing: Boolean,
    modifier: Modifier = Modifier,
    colors: Map<String, LayoutColor> = emptyMap(),
    // 插件声明 apiVersion ≥ 1.12：开放封面、调色板与进度字段，CSP 放开 data: 图片
    extended: Boolean = false,
    wantsCover: Boolean = false,
    // 画布下方有原生背景时不再铺主题底色
    transparent: Boolean = false
) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val dark = MelodiaColors.IsDark
    val motion = LocalUiMotion.current.enabled
    val density = LocalDensity.current.density
    val context = LocalContext.current
    val info = if (extended) LocalPluginCanvasInfo.current else null
    val palette = info?.palette.orEmpty()
    var size by remember { mutableStateOf(IntSize.Zero) }
    // 按名称分组，颜色增删时各自的过渡状态不串位
    val resolvedColors = colors.toSortedMap().mapValues { (name, value) ->
        key(name) {
            val target = value.resolve(LayoutCoverColors(base, base, palette))
            animateColorAsState(target, uiTween(800), label = "canvasColor").value
        }
    }
    // 调色板逐个颜色过渡；数量不足时目标退回 base，只输出实际有的个数
    val animatedPalette = List(COVER_PALETTE_SIZE) { index ->
        key(index) { animateColorAsState(palette.getOrNull(index) ?: base, uiTween(800), label = "canvasPalette").value }
    }.take(palette.size)
    val cover by produceState<CanvasCoverImage?>(null, wantsCover && extended, info?.coverUrl) {
        value = if (wantsCover && extended) info?.coverUrl?.let { loadCanvasCover(context, it) } else null
    }
    var syncedPositionMs by remember { mutableLongStateOf(0L) }
    val latestInfo by rememberUpdatedState(info)
    val visible = lifecycle.isAtLeast(Lifecycle.State.RESUMED)
    if (info != null) {
        LaunchedEffect(info.trackId, info.isPlaying, visible) {
            if (!visible) return@LaunchedEffect
            var anchorPosition = latestInfo?.positionProvider?.invoke() ?: 0L
            var anchorAt = SystemClock.elapsedRealtime()
            syncedPositionMs = anchorPosition
            while (true) {
                delay(POSITION_POLL_MS)
                val now = latestInfo?.positionProvider?.invoke() ?: break
                val wall = SystemClock.elapsedRealtime()
                val expected = anchorPosition + if (info.isPlaying) wall - anchorAt else 0L
                if (abs(now - expected) > SEEK_TOLERANCE_MS || wall - anchorAt >= POSITION_SYNC_MS) {
                    anchorPosition = now
                    anchorAt = wall
                    syncedPositionMs = now
                }
            }
        }
    }
    // 3.5.35 B：组合期只重算输入 key；JSON 首帧同步构建（AndroidView factory/onPageFinished
    // 需要完整 state），后续 key 变化经 ≥250ms 节流窗口合并下发（下发内容始终为最新输入）
    val stateInputs = CanvasStateInputs(
        widthPx = size.width,
        heightPx = size.height,
        density = density,
        dark = dark,
        motion = motion,
        visible = visible,
        playing = playing,
        base = base,
        colors = resolvedColors,
        palette = animatedPalette,
        extended = extended,
        wantsCover = wantsCover,
        cover = cover,
        trackId = info?.trackId,
        durationMs = info?.durationMs ?: 0L,
        positionMs = syncedPositionMs
    )
    var state by remember { mutableStateOf(buildCanvasStateJson(stateInputs)) }
    var emittedInputs by remember { mutableStateOf(stateInputs) }
    var lastEmitAtMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(stateInputs) {
        if (stateInputs == emittedInputs) return@LaunchedEffect
        val wait = canvasStateEmitDelayMs(lastEmitAtMs, SystemClock.elapsedRealtime())
        if (wait > 0) delay(wait)
        state = buildCanvasStateJson(stateInputs)
        emittedInputs = stateInputs
        lastEmitAtMs = SystemClock.elapsedRealtime()
    }
    Box(
        modifier.then(if (transparent) Modifier else Modifier.background(MaterialTheme.colorScheme.background)).onSizeChanged { size = it }
    ) {
        // 非前台时销毁整个文档，插件定时器不能继续跑
        if (visible) key(script, extended) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { BackgroundCanvasView(it, script, extended) },
                update = { it.bind(state) },
                onRelease = { it.stopLoading(); it.loadUrl("about:blank"); it.removeAllViews(); it.destroy() }
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private class BackgroundCanvasView(context: Context, private val script: String, private val extended: Boolean) : WebView(context) {
    private var ready = false
    private var state = "{}"
    init {
        // WebView 按 layoutParams 计算 CSS 视口，WRAP_CONTENT 会让百分比高度为 0
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        setBackgroundColor(AndroidColor.TRANSPARENT)
        isFocusable = false
        isClickable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        settings.javaScriptEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.domStorageEnabled = false
        settings.blockNetworkLoads = true
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        settings.setSupportMultipleWindows(false)
        webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                android.util.Log.d("PluginCanvas", message.message()); return true
            }
            override fun onPermissionRequest(request: PermissionRequest) = request.deny()
            override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult): Boolean { result.cancel(); return true }
        }
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                if (extended && request.url.scheme == "data") null
                else WebResourceResponse("text/plain", "UTF-8", java.io.ByteArrayInputStream(byteArrayOf()))
            override fun onPageFinished(view: WebView, url: String) {
                evaluateJavascript("try { " + script + "\n; true } catch(e) { console.error('background entry failed: '+e); false }") { result ->
                    ready = result == "true"
                    if (ready) evaluateJavascript("window.__applyBackground($state)", null)
                }
            }
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                ready = false
                visibility = GONE
                return true
            }
        }
        loadDataWithBaseURL(null, document(extended), "text/html", "UTF-8", null)
    }
    override fun dispatchTouchEvent(event: MotionEvent): Boolean = false
    fun bind(json: String) {
        if (state == json && ready) return
        state = json
        if (ready) evaluateJavascript("window.__applyBackground($json)", null)
    }
    companion object {
        // 1.12 起的插件额外允许 data: 图片（封面），其余限制不变
        private fun document(extended: Boolean) = DOCUMENT.replace("__IMG_SRC__", if (extended) "; img-src data:" else "")

        private val DOCUMENT = """
            <!doctype html><meta name="viewport" content="width=device-width,initial-scale=1">
            <meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; connect-src 'none'__IMG_SRC__">
            <style>html,body{margin:0;width:100%;height:100%;overflow:hidden;background:transparent}canvas{width:100%;height:100%;display:block}</style>
            <canvas id="surface"></canvas><script>
            (()=>{
              const canvas=document.getElementById('surface'),ctx=canvas.getContext('2d');
              let state={},raf=0,last=0,time=0,failed=false,lastTrack=null,lastPos=null,posAt=0,trackAt=0;
              window.background={version:1,render:null,onState:null};
              function draw(now){
                raf=0;
                if(failed)return;
                const moving=state.playing&&state.motion&&state.visible;
                if(!last||now-last>=1000/30||!moving){
                  if(moving&&last)time+=Math.min(now-last,100);
                  last=now;
                  try{ctx.setTransform(1,0,0,1,0,0);ctx.clearRect(0,0,canvas.width,canvas.height);
                    ctx.scale(state.pixelRatio,state.pixelRatio);
                    if(background.render)background.render(ctx,state,time);
                  }catch(e){console.error('background render failed: '+e);failed=true;ctx.setTransform(1,0,0,1,0,0);ctx.clearRect(0,0,canvas.width,canvas.height);return;}
                }
                if(moving)raf=requestAnimationFrame(draw);
              }
              window.__applyBackground=s=>{
                state=s;
                if(s.trackId!==undefined){
                  if(s.trackId!==lastTrack){trackAt=lastTrack===null?time-1e6:time;lastTrack=s.trackId;lastPos=s.positionMs;posAt=time;}
                  else if(s.positionMs!==lastPos){lastPos=s.positionMs;posAt=time;}
                  s.positionAt=posAt;s.trackChangedAt=trackAt;
                }
                const maxRatio=Math.sqrt(1000000/Math.max(1,s.width*s.height));
                state.pixelRatio=Math.max(0.25,Math.min(s.pixelRatio,maxRatio));
                const w=Math.max(1,Math.round(s.width*state.pixelRatio)),h=Math.max(1,Math.round(s.height*state.pixelRatio));
                if(canvas.width!==w||canvas.height!==h){canvas.width=w;canvas.height=h;}
                if(raf)cancelAnimationFrame(raf);last=0;
                try{if(background.onState)background.onState(state);}catch(e){failed=true;}
                draw(performance.now());
              };
            })();
            </script>
        """.trimIndent()
    }
}
