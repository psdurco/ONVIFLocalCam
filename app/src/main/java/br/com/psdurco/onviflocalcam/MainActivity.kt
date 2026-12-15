package br.com.psdurco.onviflocalcam

import android.app.Activity
import android.app.AlertDialog
import android.app.ProgressDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.text.method.LinkMovementMethod
import android.text.util.Linkify
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.URI

class MainActivity : Activity() {

    private lateinit var store: Store
    private lateinit var settingsPrefs: SharedPreferences
    private lateinit var db: Db
    private var cameras = mutableListOf<Camera>()

    private lateinit var root: FrameLayout
    private lateinit var libVlc: LibVLC

    private val scope: CoroutineScope = MainScope()
    private var discoverJob: Job? = null

    private val sessions = mutableListOf<Session>()

    // Navegação (pilha de "voltar")
    private val backStack = ArrayDeque<() -> Unit>()

    // Estado de reprodução
    private var gridLayoutSize = 4
    private val gridCameraIds = mutableListOf<String>()
    private var fullscreenId: String? = null
    private var currentScale = 1.0f
    private var fullscreenBar: LinearLayout? = null
    private var hideBarJob: Job? = null
    private var gridBar: LinearLayout? = null
    private var gridBarHideJob: Job? = null
    private var barReturnFocus: View? = null

    // Configurações de reprodução
    private var networkCachingMs = 300
    private var useTcp = true
    private var hwDecode = true
    private var audioEnabled = false

    private enum class Screen { HOME, LIST, GRID, FULLSCREEN }
    private var screen = Screen.HOME

    companion object {
        private const val REQ_EXPORT = 100
        private const val REQ_IMPORT = 101

        /**
         * Câmera de exemplo, semeada apenas na primeira execução.
         *
         * Câmeras da linha EKASA não expõem ONVIF: o acesso é somente por RTSP e
         * o cadastro é manual, usando esta URL como modelo (usuário, senha, IP,
         * porta e caminho do stream reais). O endereço e a senha abaixo são
         * apenas ilustrativos: nenhum dado de rede real é distribuído no APK.
         */
        private val DEFAULT_CAMERA = Camera(
            name = "EKASA",
            endpoint = "",
            rtspUrl = "rtsp://usuario:*****@10.10.10.10:8554/stream1",
            rtspUrlSecondary = "",
            user = "",
            password = "",
            favorite = true
        )
    }

    // ---------------------------------------------------------------------
    // Ciclo de vida
    // ---------------------------------------------------------------------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        store = Store(this)
        settingsPrefs = getSharedPreferences("onviflocalcam_settings", Context.MODE_PRIVATE)
        db = Db(this)
        db.purgeExpired()
        loadPlaybackSettings()
        cameras = store.loadCameras().toMutableList()
        if (cameras.isEmpty() && !store.isSeeded()) {
            cameras.add(DEFAULT_CAMERA)
            store.saveCameras(cameras)
            store.setSeeded()
        }

        setContentView(R.layout.activity_main)
        root = findViewById(R.id.root)

        libVlc = createLibVLC()
        restoreAndStart()
    }

    override fun onStart() {
        super.onStart()
        if (screen == Screen.GRID || screen == Screen.FULLSCREEN) {
            resumePlayback()
        }
    }

    override fun onStop() {
        stopSessions()
        super.onStop()
    }

    override fun onDestroy() {
        scope.cancel()
        discoverJob?.cancel()
        stopSessions()
        runCatching { libVlc.release() }
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        navigateBack()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (screen == Screen.GRID) {
                // Qualquer tecla do controle traz a barra de volta por alguns segundos.
                showGridControls()
            } else if (screen == Screen.FULLSCREEN) {
                when (event.keyCode) {
                    KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP -> { showFullscreenControls(); zoomBy(0.25f); return true }
                    KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN -> { showFullscreenControls(); zoomBy(-0.25f); return true }
                }
                // Qualquer tecla do controle traz a barra de volta por alguns segundos.
                showFullscreenControls()
            }
            // A barra sobrepõe a área de vídeo (mesma borda inferior): o foco sobe
            // dela com DPAD_UP e desce para ela com DPAD_DOWN quando não há mais
            // nada abaixo do item focado.
            val bar = when (screen) {
                Screen.GRID -> gridBar
                Screen.FULLSCREEN -> fullscreenBar
                else -> null
            }
            if (bar != null && bar.visibility == View.VISIBLE) {
                if (bar.findFocus() != null) {
                    if (event.keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                        val target = barReturnFocus?.takeIf { it.isAttachedToWindow }
                        barReturnFocus = null
                        if (target != null) target.requestFocus() else focusContent()
                        return true
                    }
                } else if (event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    val cur = currentFocus
                    val below = cur?.focusSearch(View.FOCUS_DOWN)
                    if (cur != null && (below == null || below === cur)) {
                        barReturnFocus = cur
                        (bar.getChildAt(0) ?: bar).requestFocus()
                        return true
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    /** Devolve o foco ao conteúdo da tela atual (vídeo em tela cheia ou grade). */
    private fun focusContent() {
        val first = root.getChildAt(0) ?: return
        if (first is ViewGroup && !first.isFocusable) {
            for (i in 0 until first.childCount) {
                val c = first.getChildAt(i)
                if (c.isFocusable) {
                    c.requestFocus()
                    return
                }
            }
        } else {
            first.requestFocus()
        }
    }

    private fun pushBack(previous: () -> Unit) {
        backStack.addLast(previous)
    }

    private fun navigateBack() {
        if (backStack.isNotEmpty()) {
            backStack.removeLast().invoke()
        } else if (screen != Screen.HOME) {
            renderHome()
        } else {
            finish()
        }
    }

    private fun zoomBy(delta: Float) {
        val p = fullscreenSession()?.player ?: return
        currentScale = (currentScale + delta).coerceIn(1.0f, 4.0f)
        runCatching { p.setScale(currentScale) }
    }

    private fun showFullscreenControls() {
        fullscreenBar?.visibility = View.VISIBLE
        hideBarJob?.cancel()
        hideBarJob = scope.launch {
            delay(4000)
            val bar = fullscreenBar ?: return@launch
            if (screen != Screen.FULLSCREEN) return@launch
            // Enquanto o foco estiver em um botão da barra, mantém visível.
            if (bar.findFocus() != null) {
                showFullscreenControls()
                return@launch
            }
            bar.visibility = View.GONE
        }
    }

    private fun resumePlayback() {
        if (screen == Screen.FULLSCREEN) {
            fullscreenId?.let { playSingle(it) } ?: renderHome()
        } else if (screen == Screen.GRID) {
            playGrid()
        }
    }

    // ---------------------------------------------------------------------
    // Configurações de reprodução
    // ---------------------------------------------------------------------

    private fun loadPlaybackSettings() {
        networkCachingMs = settingsPrefs.getInt("network_caching", 300)
        useTcp = settingsPrefs.getBoolean("use_tcp", true)
        hwDecode = settingsPrefs.getBoolean("hw_decode", true)
        audioEnabled = settingsPrefs.getBoolean("audio", false)
    }

    private fun createLibVLC(): LibVLC {
        val options = ArrayList<String>()
        options.add("--no-video-title-show")
        options.add("--no-audio-time-stretch")
        options.add("--network-caching=$networkCachingMs")
        options.add("--live-caching=$networkCachingMs")
        // Menos latência em transmissões ao vivo na LAN.
        options.add("--clock-jitter=0")
        if (useTcp) options.add("--rtsp-tcp")
        return LibVLC(this, options)
    }

    private fun rebuildLibVLC() {
        stopSessions()
        runCatching { libVlc.release() }
        libVlc = createLibVLC()
        if (screen == Screen.GRID || screen == Screen.FULLSCREEN) resumePlayback()
    }

    /** Modo imersivo: oculta as barras do sistema durante a reprodução. */
    @Suppress("DEPRECATION")
    private fun applyImmersive(on: Boolean) {
        window.decorView.systemUiVisibility = if (on) {
            View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        } else {
            0
        }
    }

    // ---------------------------------------------------------------------
    // Navegação / telas
    // ---------------------------------------------------------------------

    private fun clearContent() {
        stopSessions()
        hideBarJob?.cancel()
        gridBarHideJob?.cancel()
        fullscreenBar = null
        gridBar = null
        root.removeAllViews()
    }

    private fun renderHome() {
        screen = Screen.HOME
        clearContent()
        applyImmersive(false)
        backStack.clear()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
        }
        addTitle(box, getString(R.string.app_name))
        box.addView(menuButton(getString(R.string.menu_view), R.drawable.ic_view) { chooseGrid() })
        box.addView(menuButton(getString(R.string.menu_discover), R.drawable.ic_discover) { discover() })
        box.addView(menuButton(getString(R.string.menu_add), R.drawable.ic_add) { edit(null, "") })
        box.addView(menuButton(getString(R.string.menu_cameras), R.drawable.ic_cameras) { pushBack(::renderHome); renderList() })
        box.addView(menuButton(getString(R.string.menu_favorites), R.drawable.ic_favorite) { pushBack(::renderHome); renderFavorites() })
        box.addView(menuButton(getString(R.string.menu_settings), R.drawable.ic_settings) { openSettings() })
        box.addView(menuButton(getString(R.string.menu_diagnostics), R.drawable.ic_diag) { showDiagnostics() })
        box.addView(menuButton(getString(R.string.menu_about), R.drawable.ic_about) { showAbout() })
        val scroll = ScrollView(this).apply { addView(box) }
        root.addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun addTitle(parent: LinearLayout, text: String) {
        parent.addView(TextView(this).apply {
            setText(text)
            textSize = 26f
            setTextColor(color(R.color.text_primary))
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 0, 0, 24)
        })
    }

    private fun menuButton(label: String, icon: Int = 0, action: () -> Unit): Button =
        Button(this).apply {
            text = label
            textSize = 18f
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setTextColor(color(R.color.text_primary))
            setBackgroundResource(R.drawable.bg_button)
            isFocusable = true
            isClickable = true
            setOnClickListener { action() }
            if (icon != 0) {
                setCompoundDrawablesWithIntrinsicBounds(icon, 0, 0, 0)
                compoundDrawablePadding = dp(12)
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)
            ).apply { bottomMargin = dp(10) }
        }

    private fun renderList() {
        screen = Screen.LIST
        clearContent()
        applyImmersive(false)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 16, 24, 16)
        }
        addTitle(box, getString(R.string.menu_cameras))
        if (cameras.isEmpty()) {
            box.addView(TextView(this).apply {
                text = getString(R.string.list_empty)
                textSize = 18f
                setTextColor(color(R.color.text_secondary))
            })
        }
        cameras.forEachIndexed { i, c ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val fav = Button(this).apply {
                text = if (c.favorite) "★" else "☆"
                textSize = 20f
                setBackgroundResource(R.drawable.bg_button)
                setOnClickListener {
                    cameras[i] = c.copy(favorite = !c.favorite)
                    persistCameras()
                    renderList()
                }
            }
            row.addView(fav, LinearLayout.LayoutParams(dp(52), dp(56)))
            val playBtn = Button(this).apply {
                text = c.name
                textSize = 18f
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setTextColor(color(R.color.text_primary))
                setBackgroundResource(R.drawable.bg_button)
                setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_view, 0, 0, 0)
                compoundDrawablePadding = dp(10)
                setOnClickListener { pushBack(::renderList); playSingle(c.id) }
            }
            row.addView(playBtn, LinearLayout.LayoutParams(0, dp(56), 1f))
            val cfg = Button(this).apply {
                text = getString(R.string.list_configure)
                textSize = 14f
                setBackgroundResource(R.drawable.bg_button)
                setOnClickListener { edit(i, c.endpoint) }
            }
            row.addView(cfg, LinearLayout.LayoutParams(0, dp(56), 1f))
            box.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)).apply {
                bottomMargin = dp(10)
            })
        }
        val scroll = ScrollView(this).apply { addView(box) }
        root.addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun renderFavorites() {
        screen = Screen.LIST
        clearContent()
        applyImmersive(false)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 16, 24, 16)
        }
        addTitle(box, getString(R.string.menu_favorites))
        val favs = cameras.filter { it.favorite }
        if (favs.isEmpty()) {
            box.addView(TextView(this).apply {
                text = getString(R.string.list_empty)
                textSize = 18f
                setTextColor(color(R.color.text_secondary))
            })
        }
        favs.forEach { c ->
            box.addView(menuButton(c.name, R.drawable.ic_view) { pushBack(::renderFavorites); playSingle(c.id) })
        }
        val scroll = ScrollView(this).apply { addView(box) }
        root.addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    // ---------------------------------------------------------------------
    // Seleção de layout e câmeras
    // ---------------------------------------------------------------------

    private fun chooseGrid() {
        if (cameras.isEmpty()) {
            say(getString(R.string.err_no_cameras))
            return
        }
        val layoutOptions = arrayOf(
            getString(R.string.layout_1), getString(R.string.layout_2),
            getString(R.string.layout_4), getString(R.string.layout_6),
            getString(R.string.layout_9), getString(R.string.layout_16)
        )
        val layoutSizes = intArrayOf(1, 2, 4, 6, 9, 16)
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.play_choose_layout))
            .setItems(layoutOptions) { _, which -> pickCameras(layoutSizes[which]) }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    private fun pickCameras(layoutSize: Int) {
        val checked = BooleanArray(cameras.size)
        gridCameraIds.forEach { id ->
            val idx = cameras.indexOfFirst { it.id == id }
            if (idx >= 0) checked[idx] = true
        }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.play_select_title))
            .setMultiChoiceItems(cameras.map { it.name }.toTypedArray(), checked) { _, i, b -> checked[i] = b }
            .setPositiveButton(getString(R.string.play_now)) { _, _ ->
                val ids = checked.indices.filter { checked[it] }.map { cameras[it].id }.take(16)
                if (ids.isEmpty()) {
                    say(getString(R.string.err_no_cameras))
                } else {
                    gridLayoutSize = layoutSize
                    gridCameraIds.clear()
                    gridCameraIds.addAll(ids.take(layoutSize))
                    if (screen == Screen.HOME) pushBack(::renderHome)
                    playGrid()
                }
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    // ---------------------------------------------------------------------
    // Reprodução (grade e tela cheia)
    // ---------------------------------------------------------------------

    private fun playGrid() {
        screen = Screen.GRID
        fullscreenId = null
        clearContent()
        applyImmersive(true)
        val grid = GridLayout(this).apply {
            columnCount = gridColumns(gridLayoutSize)
            rowCount = gridRows(gridLayoutSize)
        }
        for (pos in 0 until gridLayoutSize) {
            val cam = gridCameraIds.getOrNull(pos)?.let { id -> cameras.firstOrNull { it.id == id } }
            val cell = buildCell(cam, pos)
            val lp = GridLayout.LayoutParams()
            lp.width = 0
            lp.height = 0
            lp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
            lp.rowSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
            grid.addView(cell, lp)
        }
        root.addView(grid, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val bar = buildGridControls()
        gridBar = bar
        root.addView(bar, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM
        ))
        showGridControls()
        persistLayout()
    }

    /** Exibe a barra da grade e agenda a auto-ocultação (reaparece ao pressionar
     *  qualquer tecla do controle, como na tela cheia). */
    private fun showGridControls() {
        val bar = gridBar ?: return
        if (screen != Screen.GRID) return
        bar.visibility = View.VISIBLE
        gridBarHideJob?.cancel()
        gridBarHideJob = scope.launch {
            delay(4000)
            if (screen != Screen.GRID || gridBar !== bar) return@launch
            // Enquanto o foco estiver em um botão da barra, mantém visível.
            if (bar.findFocus() != null) {
                showGridControls()
                return@launch
            }
            bar.visibility = View.GONE
        }
    }

    private fun buildCell(cam: Camera?, pos: Int): FrameLayout {
        val cell = FrameLayout(this).apply {
            setBackgroundResource(R.drawable.bg_cell)
            isFocusable = true
            isClickable = true
            isFocusableInTouchMode = true
        }
        if (cam != null) {
            val video = VLCVideoLayout(this)
            cell.addView(video, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            val status = TextView(this).apply {
                text = getString(R.string.play_waiting)
                setTextColor(Color.WHITE)
                textSize = 14f
                setPadding(8, 8, 8, 8)
                gravity = Gravity.TOP or Gravity.END
                setBackgroundColor(0x66000000.toInt())
            }
            cell.addView(status, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END))
            val name = TextView(this).apply {
                text = cam.name
                setTextColor(Color.WHITE)
                textSize = 13f
                setPadding(8, 8, 8, 8)
                setBackgroundColor(0x66000000.toInt())
            }
            cell.addView(name, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
            cell.setOnClickListener { pushBack(::playGrid); playSingle(cam.id) }
            Session(cell, cam, useSecondary = true, status).also {
                sessions.add(it)
                it.start()
            }
        } else {
            val add = TextView(this).apply {
                text = "+"
                textSize = 48f
                gravity = Gravity.CENTER
                setTextColor(color(R.color.text_secondary))
            }
            cell.addView(add, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            cell.setOnClickListener { pickCameras(gridLayoutSize) }
        }
        return cell
    }

    private fun buildGridControls(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(0xcc000000.toInt())
            setPadding(8, 8, 8, 8)
        }
        fun iconBtn(icon: Int, action: () -> Unit): ImageButton =
            ImageButton(this).apply {
                setImageResource(icon)
                setBackgroundResource(R.drawable.bg_button)
                isFocusable = true
                isClickable = true
                setOnClickListener { action() }
            }
        bar.addView(iconBtn(R.drawable.ic_grid) { chooseLayoutDuringPlayback() }, LinearLayout.LayoutParams(0, dp(48), 1f))
        bar.addView(iconBtn(R.drawable.ic_cameras) { pickCameras(gridLayoutSize) }, LinearLayout.LayoutParams(0, dp(48), 1f))
        bar.addView(iconBtn(R.drawable.ic_refresh) { reconnectAll() }, LinearLayout.LayoutParams(0, dp(48), 1f))
        bar.addView(iconBtn(R.drawable.ic_home) { renderHome() }, LinearLayout.LayoutParams(0, dp(48), 1f))
        return bar
    }

    private fun chooseLayoutDuringPlayback() {
        val layoutOptions = arrayOf(
            getString(R.string.layout_1), getString(R.string.layout_2),
            getString(R.string.layout_4), getString(R.string.layout_6),
            getString(R.string.layout_9), getString(R.string.layout_16)
        )
        val layoutSizes = intArrayOf(1, 2, 4, 6, 9, 16)
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.play_choose_layout))
            .setItems(layoutOptions) { _, which ->
                gridLayoutSize = layoutSizes[which]
                while (gridCameraIds.size > gridLayoutSize) gridCameraIds.removeAt(gridCameraIds.size - 1)
                playGrid()
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    private fun reconnectAll() {
        sessions.forEach { it.reconnect() }
    }

    private fun fullscreenSession(): Session? = sessions.firstOrNull { !it.useSecondary }

    private fun playSingle(cameraId: String) {
        val cam = cameras.firstOrNull { it.id == cameraId } ?: return
        screen = Screen.FULLSCREEN
        fullscreenId = cameraId
        clearContent()
        applyImmersive(true)

        val container = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            isFocusable = true
            isClickable = true
            isFocusableInTouchMode = true
            setOnClickListener {
                if (fullscreenBar?.visibility == View.VISIBLE) {
                    hideBarJob?.cancel()
                    fullscreenBar?.visibility = View.GONE
                } else {
                    showFullscreenControls()
                }
            }
        }
        val video = VLCVideoLayout(this)
        container.addView(video, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val status = TextView(this).apply {
            text = getString(R.string.play_waiting)
            setTextColor(Color.WHITE)
            textSize = 16f
            setPadding(12, 12, 12, 12)
            setBackgroundColor(0x66000000.toInt())
        }
        container.addView(status, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END))
        root.addView(container, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        fullscreenBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(0xcc000000.toInt())
            setPadding(8, 8, 8, 8)
            visibility = View.GONE
        }
        val bar = fullscreenBar!!
        fun iconBtn(icon: Int, action: () -> Unit): ImageButton =
            ImageButton(this).apply {
                setImageResource(icon)
                setBackgroundResource(R.drawable.bg_button)
                isFocusable = true
                isClickable = true
                setOnClickListener { action() }
            }
        bar.addView(iconBtn(R.drawable.ic_back) { navigateBack() }, LinearLayout.LayoutParams(0, dp(48), 1f))
        bar.addView(iconBtn(R.drawable.ic_audio) {
            audioEnabled = !audioEnabled
            settingsPrefs.edit().putBoolean("audio", audioEnabled).apply()
            fullscreenSession()?.player?.volume = if (audioEnabled) 100 else 0
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        bar.addView(iconBtn(R.drawable.ic_refresh) {
            val s = fullscreenSession()
            if (s != null) s.reconnect() else playSingle(cameraId)
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        bar.addView(iconBtn(R.drawable.ic_home) { renderHome() }, LinearLayout.LayoutParams(0, dp(48), 1f))
        root.addView(bar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        showFullscreenControls()

        Session(container, cam, useSecondary = false, status).also {
            sessions.add(it)
            it.start()
        }
    }

    private fun gridColumns(size: Int): Int = when (size) {
        1 -> 1
        2 -> 2
        4 -> 2
        6 -> 3
        9 -> 3
        16 -> 4
        else -> 3
    }

    private fun gridRows(size: Int): Int = when (size) {
        1 -> 1
        2 -> 1
        4 -> 2
        6 -> 2
        9 -> 3
        16 -> 4
        else -> 3
    }

    private fun persistLayout() {
        store.saveLayoutSize(gridLayoutSize)
        store.saveLastLayout(gridCameraIds)
    }

    private fun restoreAndStart() {
        val ids = store.lastCameraIds().filter { id -> cameras.any { it.id == id } }
        val size = store.lastLayoutSize()
        if (ids.isNotEmpty()) {
            gridLayoutSize = when {
                size in 1..16 -> size
                ids.size >= 9 -> 16
                ids.size >= 6 -> 9
                ids.size >= 4 -> 4
                ids.size >= 2 -> 2
                else -> 1
            }
            gridCameraIds.clear()
            gridCameraIds.addAll(ids.take(gridLayoutSize))
            playGrid()
        } else {
            renderHome()
        }
    }

    // ---------------------------------------------------------------------
    // Sessão de reprodução (LibVLC + reconexão)
    // ---------------------------------------------------------------------

    private inner class Session(
        val container: FrameLayout,
        val camera: Camera,
        val useSecondary: Boolean,
        val statusView: TextView?
    ) {
        var player: MediaPlayer? = null
        private var media: Media? = null
        private var job: Job? = null
        private var closed = false
        private var failures = 0
        private var lastActivity = 0L
        private var lastDecodedVideo = 0

        private val streamUrl: String
            get() = if (useSecondary && camera.rtspUrlSecondary.isNotBlank()) camera.rtspUrlSecondary else camera.rtspUrl

        fun start() {
            if (closed) return
            try {
                val p = MediaPlayer(libVlc)
                player = p
                lastActivity = 0L
                lastDecodedVideo = 0
                val video = container.getChildAt(0) as? VLCVideoLayout
                if (video != null) p.attachViews(video, null, false, false)
                val m = Media(libVlc, Uri.parse(streamUrl))
                media = m
                m.setHWDecoderEnabled(hwDecode, false)
                if (useTcp) m.addOption(":rtsp-tcp")
                m.addOption(":network-caching=$networkCachingMs")
                m.addOption(":clock-jitter=0")
                m.addOption(":drop-late-frames")
                m.addOption(":skip-frames")
                if (camera.user.isNotEmpty()) {
                    m.addOption(":rtsp-user=${camera.user}")
                    m.addOption(":rtsp-pwd=${camera.password}")
                }
                p.media = m
                p.setEventListener { event ->
                    if (closed || player !== p) return@setEventListener
                    when (event.type) {
                        MediaPlayer.Event.Playing -> {
                            failures = 0
                            lastActivity = System.currentTimeMillis()
                            statusView?.text = ""
                        }
                        MediaPlayer.Event.TimeChanged -> {
                            lastActivity = System.currentTimeMillis()
                        }
                        MediaPlayer.Event.EncounteredError,
                        MediaPlayer.Event.EndReached -> {
                            db.logEvent(camera.name, "erro", getString(R.string.log_vlc_event, event.type.toString()))
                            showReconnecting()
                            scheduleReconnect()
                        }
                    }
                }
                p.volume = if (!useSecondary && audioEnabled) 100 else 0
                p.play()
                job?.cancel()
                job = scope.launch {
                    delay(20000)
                    if (player === p && !p.isPlaying) {
                        showReconnecting()
                        scheduleReconnect()
                    }
                }
                // Watchdog de travamento: detecta ausência de progresso de
                // quadros (statísticas) ou de tempo e reinicia a exibição.
                scope.launch {
                    while (isActive && player === p && !closed) {
                        delay(10000)
                        if (player !== p || closed) break
                        if (!p.isPlaying) continue
                        val decoded = runCatching { m.stats?.decodedVideo ?: 0 }.getOrDefault(0)
                        if (decoded > lastDecodedVideo) {
                            lastDecodedVideo = decoded
                            lastActivity = System.currentTimeMillis()
                        }
                        if (lastActivity > 0 && System.currentTimeMillis() - lastActivity > 45000) {
                            db.logEvent(camera.name, "travou", getString(R.string.log_stall))
                            showReconnecting()
                            scheduleReconnect()
                        }
                    }
                }
            } catch (_: Exception) {
                showReconnecting()
                scheduleReconnect()
            }
        }

        private fun showReconnecting() {
            statusView?.text = getString(R.string.play_reconnecting)
        }

        fun reconnect() {
            if (closed) return
            job?.cancel()
            release()
            failures = 0
            db.logEvent(camera.name, "reconexao", getString(R.string.log_reconnect_manual))
            start()
        }

        private fun scheduleReconnect() {
            if (closed) return
            job?.cancel()
            failures++
            val backoff = (1000L shl failures.coerceAtMost(5))
            job = scope.launch {
                delay(backoff)
                if (closed) return@launch
                db.logEvent(camera.name, "reconexao", getString(R.string.log_reconnect_attempt, backoff))
                release()
                start()
            }
        }

        fun release() {
            val p = player
            player = null
            if (p != null) {
                runCatching { p.setEventListener(null) }
                runCatching { p.stop() }
                runCatching { p.detachViews() }
                runCatching { p.release() }
            }
            val m = media
            media = null
            if (m != null) {
                runCatching { m.release() }
            }
        }

        fun close() {
            closed = true
            job?.cancel()
            release()
        }
    }

    private fun stopSessions() {
        sessions.forEach { it.close() }
        sessions.clear()
    }

    // ---------------------------------------------------------------------
    // Descoberta
    // ---------------------------------------------------------------------

    private fun wifiMulticastLock(): WifiManager.MulticastLock {
        val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        return wm.createMulticastLock("onviflocalcam").apply { setReferenceCounted(false) }
    }

    /** Rótulo do dispositivo descoberto, no idioma atual do sistema. */
    private fun labelOf(dev: Onvif.FoundDevice): String = when (dev.kind) {
        Onvif.DeviceKind.ONVIF -> getString(R.string.disc_label_onvif, dev.host)
        Onvif.DeviceKind.RTSP_TUYA -> getString(R.string.disc_label_rtsp_tuya, dev.host)
        Onvif.DeviceKind.RTSP -> getString(R.string.disc_label_rtsp, dev.host)
    }

    private fun discover() {
        val dialog = ProgressDialog(this)
        dialog.setTitle(getString(R.string.disc_title))
        dialog.setMessage(getString(R.string.disc_searching))
        dialog.setCancelable(true)
        dialog.setButton(ProgressDialog.BUTTON_NEGATIVE, getString(R.string.disc_cancel)) { _, _ ->
            discoverJob?.cancel()
            dialog.dismiss()
        }
        dialog.show()

        discoverJob = scope.launch {
            val results = withContext(Dispatchers.IO) {
                val lock = wifiMulticastLock()
                lock.acquire()
                val ws = runCatching { Onvif.discover() }.getOrDefault(emptyList())
                lock.release()
                if (ws.isNotEmpty()) {
                    ws.distinct().map { url ->
                        val host = runCatching { java.net.URI(url).host }.getOrNull().orEmpty()
                        Onvif.FoundDevice(url, "", host, Onvif.DeviceKind.ONVIF)
                    }
                } else {
                    val found = linkedSetOf<Onvif.FoundDevice>()
                    for (base in Onvif.localSubnetBases()) {
                        if (!isActive) break
                        runOnUiThread {
                            dialog.setMessage(getString(R.string.disc_progress, 0, 254))
                        }
                        found.addAll(Onvif.scanSubnet(
                            baseAddress = base,
                            onProgress = { done, total ->
                                runOnUiThread {
                                    if (dialog.isShowing) dialog.setMessage(getString(R.string.disc_progress, done, total))
                                }
                            },
                            isCancelled = { !isActive }
                        ))
                    }
                    found.toList()
                }
            }
            if (!isActive) return@launch
            dialog.dismiss()
            if (results.isEmpty()) {
                say(getString(R.string.disc_none))
            } else {
                AlertDialog.Builder(this@MainActivity)
                    .setTitle(getString(R.string.disc_found))
                    .setItems(results.map { labelOf(it) }.toTypedArray()) { _, i ->
                        val dev = results[i]
                        edit(null, dev.endpoint, dev.rtspUrl)
                    }
                    .setNegativeButton(getString(R.string.action_close), null)
                    .show()
            }
        }
    }

    // ---------------------------------------------------------------------
    // Cadastro / edição
    // ---------------------------------------------------------------------

    private fun edit(index: Int?, prefillEndpoint: String, prefillRtsp: String = "") {
        val old = index?.let { cameras[index] }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 12, 24, 12)
        }

        fun field(hint: String, value: String, isPassword: Boolean = false): EditText =
            EditText(this).apply {
                this.hint = hint
                setText(value)
                isSingleLine = true
                if (isPassword) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                setTextColor(color(R.color.text_primary))
                setHintTextColor(color(R.color.text_secondary))
                box.addView(this, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(8)
                })
            }

        val prefillHost = when {
            old != null -> hostOf(old.endpoint)
            prefillEndpoint.isNotEmpty() ->
                if (prefillEndpoint.contains("://")) hostOf(prefillEndpoint) else prefillEndpoint
            else -> ""
        }
        val hostInput = field(getString(R.string.cam_host_hint), prefillHost)
        val portInput = field(getString(R.string.cam_port_hint), old?.let { portOf(it.endpoint) } ?: "80")
        val nameInput = field(getString(R.string.cam_name_hint), old?.name ?: "")
        val userInput = field(getString(R.string.cam_user_hint), old?.user ?: "")
        val passInput = field(getString(R.string.cam_pass_hint), old?.password ?: "", isPassword = true)
        val rtspInput = field(getString(R.string.cam_rtsp_hint), old?.rtspUrl ?: prefillRtsp)
        val rtspSecondaryInput = field(getString(R.string.cam_rtsp_secondary_hint), old?.rtspUrlSecondary ?: "")

        val query = Button(this).apply {
            text = getString(R.string.cam_query_onvif)
            setBackgroundResource(R.drawable.bg_button)
            setTextColor(color(R.color.text_primary))
        }
        box.addView(query, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)).apply { topMargin = dp(8) })

        val scroll = ScrollView(this).apply { addView(box) }

        fun endpointValue(): String {
            val host = hostInput.text.toString().trim()
            if (host.isEmpty()) return ""
            val port = Validation.parsePort(portInput.text.toString()) ?: 80
            return Validation.toOnvifEndpoint(host, port)
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle(getString(R.string.cam_title))
            .setView(scroll)
            .setNegativeButton(getString(R.string.action_cancel), null)
            .setPositiveButton(getString(R.string.action_save), null)
            .apply {
                if (index != null) {
                    setNeutralButton(getString(R.string.action_delete)) { _, _ ->
                        cameras.removeAt(index)
                        persistCameras()
                        renderList()
                    }
                }
            }
            .create()
        dialog.show()

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val name = nameInput.text.toString().trim().ifBlank { getString(R.string.cam_default_name) }
            val rtsp = rtspInput.text.toString().trim()
            if (!Validation.isValidRtsp(rtsp)) {
                say(getString(R.string.err_rtsp_invalid))
                return@setOnClickListener
            }
            val host = hostInput.text.toString().trim()
            if (host.isNotEmpty() && !Validation.isValidHost(host)) {
                say(getString(R.string.err_host_invalid))
                return@setOnClickListener
            }
            val portText = portInput.text.toString().trim()
            if (portText.isNotEmpty() && Validation.parsePort(portText) == null) {
                say(getString(R.string.err_port_invalid))
                return@setOnClickListener
            }
            val rtspSecondary = rtspSecondaryInput.text.toString().trim()
            if (rtspSecondary.isNotEmpty() && !Validation.isValidRtsp(rtspSecondary)) {
                say(getString(R.string.err_rtsp_invalid))
                return@setOnClickListener
            }
            val cam = Camera(
                id = old?.id ?: java.util.UUID.randomUUID().toString(),
                name = name,
                endpoint = endpointValue(),
                rtspUrl = rtsp,
                rtspUrlSecondary = rtspSecondary,
                user = userInput.text.toString(),
                password = passInput.text.toString(),
                favorite = old?.favorite ?: false
            )
            if (index == null) cameras.add(cam) else cameras[index] = cam
            persistCameras()
            dialog.dismiss()
            renderList()
        }

        query.setOnClickListener {
            val endpoint = endpointValue()
            val user = userInput.text.toString()
            val pass = passInput.text.toString()
            if (endpoint.isEmpty()) {
                say(getString(R.string.err_host_invalid))
                return@setOnClickListener
            }
            query.isEnabled = false
            query.text = getString(R.string.cam_testing)
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val info = Onvif.deviceInfo(endpoint, user, pass)
                        val streams = Onvif.streams(endpoint, user, pass)
                        info to streams
                    }
                }
                query.isEnabled = true
                query.text = getString(R.string.cam_query_onvif)
                if (!dialog.isShowing) return@launch
                val pair = result.getOrNull()
                if (pair == null) {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle(getString(R.string.cam_query_onvif))
                        .setMessage(getString(R.string.cam_streams_none))
                        .setPositiveButton(getString(R.string.action_close), null)
                        .show()
                    return@launch
                }
                val (info, streams) = pair
                if (streams.isEmpty()) {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle(getString(R.string.cam_query_onvif))
                        .setMessage(getString(R.string.cam_streams_none))
                        .setPositiveButton(getString(R.string.action_close), null)
                        .show()
                } else {
                    val urls = streams.map { "${it.name.ifBlank { getString(R.string.cam_profile_default) }} — ${it.url}" }.toTypedArray()
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle(getString(R.string.cam_streams_found))
                        .setItems(urls) { _, which -> rtspInput.setText(streams[which].url) }
                        .setNeutralButton(getString(R.string.cam_info)) { _, _ ->
                            AlertDialog.Builder(this@MainActivity)
                                .setTitle(getString(R.string.cam_info))
                                .setMessage(
                                    getString(
                                        R.string.cam_info_fmt,
                                        info.manufacturer.ifBlank { "—" },
                                        info.model.ifBlank { "—" },
                                        info.firmware.ifBlank { "—" },
                                        info.serialNumber.ifBlank { "—" }
                                    )
                                )
                                .setPositiveButton(getString(R.string.action_close), null)
                                .show()
                        }
                        .setPositiveButton(getString(R.string.action_close), null)
                        .show()
                }
            }
        }
    }

    private fun hostOf(endpoint: String): String =
        runCatching { URI(endpoint).host }.getOrNull().orEmpty()

    private fun portOf(endpoint: String): String {
        val p = runCatching { URI(endpoint).port }.getOrNull() ?: -1
        return if (p > 0) p.toString() else "80"
    }

    // ---------------------------------------------------------------------
    // Configurações
    // ---------------------------------------------------------------------

    private fun openSettings() {
        if (store.hasPin()) {
            val input = EditText(this).apply {
                hint = getString(R.string.settings_pin_prompt)
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            }
            AlertDialog.Builder(this)
                .setTitle(getString(R.string.menu_settings))
                .setView(input)
                .setPositiveButton(getString(R.string.action_ok)) { _, _ ->
                    if (store.checkPin(input.text.toString())) {
                        showSettings()
                    } else {
                        say(getString(R.string.err_pin_wrong))
                    }
                }
                .setNegativeButton(getString(R.string.action_cancel), null)
                .show()
        } else {
            showSettings()
        }
    }

    private fun showSettings() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 16, 24, 16)
        }

        fun toggleRow(label: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(TextView(this).apply {
                text = label
                textSize = 17f
                setTextColor(color(R.color.text_primary))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(Switch(this).apply {
                isChecked = checked
                setOnCheckedChangeListener { _, b -> onToggle(b) }
            })
            box.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(54)))
        }

        fun actionRow(label: String, action: () -> Unit) {
            box.addView(menuButton(label, 0, action))
        }

        val launcherEnabled = packageManager.getComponentEnabledSetting(
            ComponentName(this, "$packageName.Home")
        ) == android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED

        toggleRow(getString(R.string.set_hw_decode), hwDecode) {
            hwDecode = it
            settingsPrefs.edit().putBoolean("hw_decode", it).apply()
            rebuildLibVLC()
        }
        toggleRow(getString(R.string.set_audio), audioEnabled) {
            audioEnabled = it
            settingsPrefs.edit().putBoolean("audio", it).apply()
        }
        toggleRow(getString(R.string.set_tcp), useTcp) {
            useTcp = it
            settingsPrefs.edit().putBoolean("use_tcp", it).apply()
            rebuildLibVLC()
        }
        toggleRow(getString(R.string.set_autostart), store.isAutostart()) {
            setAutostart(it)
        }
        toggleRow(getString(R.string.set_launcher_enable), launcherEnabled) {
            setLauncherMode(it)
        }
        actionRow(getString(R.string.set_buffer)) { bufferDialog() }
        actionRow(getString(R.string.set_favorite_save)) {
            persistLayout()
            say(getString(R.string.favorite_saved))
        }
        if (store.lastCameraIds().isNotEmpty()) {
            actionRow(getString(R.string.set_favorite_clear)) {
                store.saveLastLayout(emptyList())
                store.saveLayoutSize(0)
                say(getString(R.string.favorite_cleared))
            }
        }
        actionRow(if (store.hasPin()) getString(R.string.set_pin_remove) else getString(R.string.set_pin_set)) {
            pinDialog(store.hasPin())
        }
        actionRow(getString(R.string.set_export)) { exportConfig() }
        actionRow(getString(R.string.set_import)) { importConfig() }

        val scroll = ScrollView(this).apply { addView(box) }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.settings_title))
            .setView(scroll)
            .setPositiveButton(getString(R.string.action_close), null)
            .show()
    }

    private fun setLauncherMode(enabled: Boolean) {
        val alias = ComponentName(this, "$packageName.Home")
        runCatching {
            packageManager.setComponentEnabledSetting(
                alias,
                if (enabled) android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                android.content.pm.PackageManager.DONT_KILL_APP
            )
            if (enabled) startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        }.onFailure {
            say(getString(R.string.launcher_unavailable))
        }
    }

    private fun transportDialog() {
        val opts = arrayOf(getString(R.string.set_tcp), getString(R.string.set_udp))
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.settings_transport_title))
            .setSingleChoiceItems(opts, if (useTcp) 0 else 1) { d, which ->
                useTcp = which == 0
                settingsPrefs.edit().putBoolean("use_tcp", useTcp).apply()
                rebuildLibVLC()
                d.dismiss()
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    private fun bufferDialog() {
        val values = intArrayOf(300, 500, 1000, 2000, 3000, 5000)
        val labels = values.map { "$it ms" }.toTypedArray()
        val current = values.indexOf(networkCachingMs).takeIf { it >= 0 } ?: 2
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.settings_buffer_title))
            .setSingleChoiceItems(labels, current) { d, which ->
                networkCachingMs = values[which]
                settingsPrefs.edit().putInt("network_caching", networkCachingMs).apply()
                rebuildLibVLC()
                d.dismiss()
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    private fun pinDialog(remove: Boolean) {
        val input = EditText(this).apply {
            hint = getString(R.string.settings_pin_new)
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this)
            .setTitle(if (remove) getString(R.string.set_pin_remove) else getString(R.string.set_pin_set))
            .setView(input)
            .setPositiveButton(getString(R.string.action_save)) { _, _ -> store.setPin(input.text.toString()) }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    private fun setAutostart(enabled: Boolean) {
        store.setAutostart(enabled)
        val receiver = ComponentName(this, BootReceiver::class.java)
        runCatching {
            packageManager.setComponentEnabledSetting(
                receiver,
                if (enabled) android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                android.content.pm.PackageManager.DONT_KILL_APP
            )
        }
    }

    // ---------------------------------------------------------------------
    // Importação / exportação
    // ---------------------------------------------------------------------

    private var pendingExportCredentials = false

    private fun exportConfig() {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.set_export))
            .setMessage(getString(R.string.export_credentials_q))
            .setPositiveButton(getString(R.string.action_no)) { _, _ -> launchExport(false) }
            .setNegativeButton(getString(R.string.action_yes)) { _, _ -> launchExport(true) }
            .setNeutralButton(getString(R.string.action_cancel), null)
            .show()
    }

    @Suppress("DEPRECATION")
    private fun launchExport(includeCredentials: Boolean) {
        pendingExportCredentials = includeCredentials
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_TITLE, "onviflocalcam.json")
        }
        startActivityForResult(intent, REQ_EXPORT)
    }

    @Suppress("DEPRECATION")
    private fun importConfig() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
        }
        startActivityForResult(intent, REQ_IMPORT)
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data ?: return
        if (resultCode != RESULT_OK) return
        scope.launch {
            when (requestCode) {
                REQ_EXPORT -> {
                    val ok = withContext(Dispatchers.IO) {
                        runCatching {
                            contentResolver.openOutputStream(uri)?.use { out ->
                                out.write(store.export(pendingExportCredentials).toByteArray(Charsets.UTF_8))
                            } != null
                        }.getOrDefault(false)
                    }
                    say(if (ok) getString(R.string.export_done, uri.lastPathSegment ?: "") else getString(R.string.export_failed))
                }
                REQ_IMPORT -> {
                    val count = withContext(Dispatchers.IO) {
                        runCatching {
                            val text = contentResolver.openInputStream(uri)?.use { ins ->
                                BufferedReader(InputStreamReader(ins, Charsets.UTF_8)).readText()
                            }.orEmpty()
                            store.importCameras(text, includeCredentials = true)
                        }.getOrDefault(-1)
                    }
                    if (count >= 0) {
                        cameras = store.loadCameras().toMutableList()
                        say(getString(R.string.import_done, count))
                        renderList()
                    } else {
                        say(getString(R.string.import_failed))
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------------
    // Diagnóstico e sobre
    // ---------------------------------------------------------------------

    private fun showDiagnostics() {
        val ips = Onvif.localIpv4Addresses()
        val ipText = if (ips.isEmpty()) getString(R.string.diag_no_ip)
        else ips.joinToString("\n") { getString(R.string.diag_local_ip, it) }
        val events = db.recentEvents(20)
        val msg = buildString {
            append(ipText)
            if (events.isNotEmpty()) {
                append("\n\n" + getString(R.string.diag_recent_events) + "\n")
                append(events.joinToString("\n"))
            }
        }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.diag_title))
            .setMessage(msg)
            .setPositiveButton(getString(R.string.action_close), null)
            .show()
    }

    private fun showAbout() {
        val tv = TextView(this).apply {
            text = getString(R.string.about_text)
            textSize = 16f
            setTextColor(color(R.color.text_primary))
            setPadding(24, 16, 24, 16)
            movementMethod = LinkMovementMethod.getInstance()
        }
        Linkify.addLinks(tv, Linkify.WEB_URLS)
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.about_title))
            .setView(tv)
            .setPositiveButton(getString(R.string.action_close), null)
            .show()
    }

    // ---------------------------------------------------------------------
    // Utilitários
    // ---------------------------------------------------------------------

    private fun persistCameras() {
        store.saveCameras(cameras)
    }

    private fun say(message: String) {
        AlertDialog.Builder(this)
            .setMessage(message)
            .setPositiveButton(getString(R.string.action_ok), null)
            .show()
    }

    private fun color(res: Int): Int = resources.getColor(res, theme)

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
