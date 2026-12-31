package com.seenly.app.live

import android.app.Activity
import android.app.NotificationManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inspector.WindowInspector
import android.view.inputmethod.EditorInfo
import androidx.appcompat.app.AppCompatDelegate
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.asImage
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.SuccessResult
import com.seenly.app.MainActivity
import com.seenly.app.SeenlyApp
import java.io.BufferedOutputStream
import java.io.DataOutputStream
import java.io.File
import java.net.InetAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.time.Duration
import java.util.Arrays
import java.util.Base64
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowSystemClock

internal const val SAMPLE_PICTURE = "sample:"

/**
 * The real app in simulated Android, kept running and connected to livephone/start.mjs,
 * which shows it on localhost. It is not a test: nothing starts it except that script.
 *
 * This thread is Android's main thread. Each turn of [run] passes on what was clicked or
 * typed, moves Android's clock to the present, and sends the part of the screen that changed.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = LiveApp::class, shadows = [AndroidStart::class])
class LivePhone {

    private val folder = File(System.getProperty("live.folder")!!)
    private val density = (System.getProperty("live.density") ?: "1").toFloat()
    private val socket = Socket(InetAddress.getLoopbackAddress(), Integer.getInteger("live.port")!!)
    private val out = DataOutputStream(BufferedOutputStream(socket.getOutputStream(), 1 shl 20))
    private val input = LinkedBlockingQueue<String>()
    private val unsent = AtomicInteger()

    private lateinit var app: SeenlyApp
    private lateinit var controller: ActivityController<MainActivity>
    private var changed = true
    private val watched = mutableSetOf<View>()
    private var lastInput = 0
    private var clockAt = System.nanoTime()
    private var touched: View? = null
    private var downAt = 0L
    private var pageDownAt = 0L
    private var startedAt = 0L
    private val shownNotifications = mutableSetOf<Any>()

    @Test
    fun run() {
        out.writeUTF(System.getProperty("live.token")!!)
        RuntimeEnvironment.setQualifiers("w375dp-h812dp-port-night-${(density * 160).toInt()}dpi")
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        app = RuntimeEnvironment.getApplication() as SeenlyApp
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        showSamplePictures(app)
        PretendFiles.install()
        runBlocking { app.container.addSampleData() }
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()

        thread(isDaemon = true) {
            socket.getInputStream().bufferedReader().forEachLine { if (it == "ack") unsent.decrementAndGet() else input.put(it) }
            Runtime.getRuntime().halt(0) // The page's server has stopped.
        }
        val screen = Screen()
        startedAt = System.nanoTime()
        var drawnAt = startedAt
        var ready = false
        while (true) {
            val began = System.nanoTime()
            // Whatever is waiting goes first, before time moves on: a click that arrived while the
            // app was busy must not turn into a long press.
            generateSequence { input.poll() }.forEach { handle(it); shadowOf(Looper.getMainLooper()).idle() }
            advanceClock()
            watchWindows()
            if (changed && screen.ready && unsent.get() < 2) {
                changed = false
                screen.send()
                drawnAt = System.nanoTime()
            }
            // The last version stays on the page until this one has finished drawing itself.
            if (!ready && drawnAt > startedAt && (began - drawnAt > 400_000_000 || began - startedAt > 6_000_000_000)) {
                ready = true
                say("ready", "")
            }
            standInForAndroid()
            val rest = 16 - (System.nanoTime() - began) / 1_000_000
            if (rest > 0) input.poll(rest, TimeUnit.MILLISECONDS)?.let(::handle)
        }
    }

    private fun advanceClock() {
        val now = System.nanoTime()
        val passed = (now - clockAt) / 1_000_000
        if (passed > 0) {
            clockAt += passed * 1_000_000
            ShadowSystemClock.advanceBy(Duration.ofMillis(passed))
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    /** Where Android would put this window: the simulator leaves dialogs in the corner. */
    private fun place(view: View): IntArray {
        val params = view.layoutParams as? WindowManager.LayoutParams ?: return intArrayOf(0, 0)
        val spot = Rect()
        val gravity = if (params.gravity == 0) Gravity.CENTER else params.gravity
        Gravity.apply(gravity, view.width, view.height, Rect(0, 0, screenWidth, screenHeight), params.x, params.y, spot, view.layoutDirection)
        return intArrayOf(spot.left, spot.top)
    }

    private val screenWidth = (375 * density).toInt()
    private val screenHeight = (812 * density).toInt()

    private fun windows(): List<View> = WindowInspector.getGlobalWindowViews().filter { it.isAttachedToWindow }

    /** Android asks each window to draw when something in it changes; that is when to send a picture. */
    private fun watchWindows() {
        val now = windows()
        if (watched.retainAll(now.toSet())) changed = true
        now.filter(watched::add).forEach { view ->
            changed = true
            view.viewTreeObserver.addOnPreDrawListener { changed = true; true }
        }
    }

    private fun handle(line: String) {
        val part = line.split(' ')
        lastInput = part[0].toInt()
        when (part[1]) {
            "down", "move", "up", "cancel" -> touch(part[1], part[2].toFloat() * density, part[3].toFloat() * density, part[4].toLong())
            "wheel" -> wheel(part[2].toFloat() * density, part[3].toFloat() * density, part[4].toFloat())
            "text" -> type(String(Base64.getDecoder().decode(part[2]), Charsets.UTF_8))
            "key" -> key(part[2])
            "back" -> back()
            "open", "share" -> controller.newIntent(PretendFiles.intent(part[1], part[2].toInt()))
            "video" -> PretendPlayer.start(app.container, part[2].toInt()) { say("note", it) }
            "offline" -> (app as LiveApp).offline = part[2] == "1"
            "font" -> { RuntimeEnvironment.setFontScale(part[2].toFloat()); startScreenAgain() }
            "full" -> { fullPicture = true; changed = true }
        }
    }

    @Volatile private var fullPicture = true

    /** The window under the finger: a dialog or menu takes every touch, as on a phone. */
    private fun windowAt(x: Float, y: Float): View? = windows().asReversed().firstOrNull { view ->
        val at = place(view)
        val inside = x >= at[0] && y >= at[1] && x < at[0] + view.width && y < at[1] + view.height
        val flags = (view.layoutParams as? WindowManager.LayoutParams)?.flags ?: 0
        val passes = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE == 0 && (inside || flags and passes == 0)
    }

    private fun touch(kind: String, x: Float, y: Float, pageTime: Long) {
        if (kind == "down") {
            touched = windowAt(x, y)
            downAt = SystemClock.uptimeMillis()
            pageDownAt = pageTime
        }
        val now = downAt + (pageTime - pageDownAt)
        val view = touched ?: return
        val action = when (kind) {
            "down" -> MotionEvent.ACTION_DOWN
            "move" -> MotionEvent.ACTION_MOVE
            "up" -> MotionEvent.ACTION_UP
            else -> MotionEvent.ACTION_CANCEL
        }
        send(view, MotionEvent.obtain(downAt, now, action, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN })
        if (action != MotionEvent.ACTION_DOWN && action != MotionEvent.ACTION_MOVE) touched = null
    }

    private fun wheel(x: Float, y: Float, turns: Float) {
        val view = windowAt(x, y) ?: return
        val now = SystemClock.uptimeMillis()
        val finger = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_MOUSE }
        val at = MotionEvent.PointerCoords().apply { this.x = x; this.y = y; setAxisValue(MotionEvent.AXIS_VSCROLL, -turns) }
        send(view, MotionEvent.obtain(now, now, MotionEvent.ACTION_SCROLL, 1, arrayOf(finger), arrayOf(at), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0))
    }

    private fun send(view: View, event: MotionEvent) {
        val at = place(view)
        event.offsetLocation(-at[0].toFloat(), -at[1].toFloat())
        if (event.action == MotionEvent.ACTION_SCROLL) view.dispatchGenericMotionEvent(event) else view.dispatchTouchEvent(event)
        event.recycle()
    }

    /** Text goes in the way a phone keyboard sends it, so Arabic works as well. */
    private fun type(text: String) {
        val field = windows().asReversed().firstNotNullOfOrNull { it.findFocus() } ?: return
        field.onCreateInputConnection(EditorInfo())?.commitText(text, 1)
    }

    private fun key(name: String) {
        val view = windows().asReversed().firstOrNull { it.findFocus() != null } ?: return
        if (name == "Enter") {
            val info = EditorInfo()
            val keyboard = view.findFocus().onCreateInputConnection(info) ?: return
            val action = info.imeOptions and EditorInfo.IME_MASK_ACTION
            if (action > EditorInfo.IME_ACTION_NONE && info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION == 0) keyboard.performEditorAction(action)
            else keyboard.commitText("\n", 1)
            return
        }
        val code = when (name) {
            "Backspace" -> KeyEvent.KEYCODE_DEL
            "Delete" -> KeyEvent.KEYCODE_FORWARD_DEL
            "ArrowLeft" -> KeyEvent.KEYCODE_DPAD_LEFT
            "ArrowRight" -> KeyEvent.KEYCODE_DPAD_RIGHT
            "Home" -> KeyEvent.KEYCODE_MOVE_HOME
            "End" -> KeyEvent.KEYCODE_MOVE_END
            else -> return
        }
        press(view, code)
    }

    private fun press(view: View, code: Int) {
        val now = SystemClock.uptimeMillis()
        view.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0))
        view.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0))
    }

    private fun back() {
        val activity = controller.get()
        val top = windows().lastOrNull()
        if (top == null || top === activity.window.decorView) activity.onBackPressedDispatcher.onBackPressed()
        else press(top, KeyEvent.KEYCODE_BACK)
    }

    /** As on a phone when the language or text size changes; the screen keeps its place. */
    private fun startScreenAgain() {
        val place = Bundle()
        controller.pause().stop().saveInstanceState(place).destroy()
        controller = Robolectric.buildActivity(MainActivity::class.java).setup(place)
    }

    /** Small replacements for the parts of Android around the app. */
    private fun standInForAndroid() {
        val activity = controller.get()
        if (activity.isFinishing) {
            say("note", "The app closed, as Back does on its first page. Opened again.")
            controller = Robolectric.buildActivity(MainActivity::class.java).setup()
            return
        }
        val locales = AppCompatDelegate.getApplicationLocales()
        val language = if (locales.isEmpty) "en" else locales[0]!!.language
        if (language != RuntimeEnvironment.getApplication().resources.configuration.locales[0].language) {
            // The pretend phone stays in the same country, as a real one does.
            RuntimeEnvironment.setQualifiers("+$language-rUS")
            startScreenAgain()
            return
        }
        shadowOf(activity).nextStartedActivityForResult?.let { request ->
            shadowOf(activity).nextStartedActivity // The same request, listed a second time.
            if (request.intent.action == Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS) giveAccess(request.intent) else pickFile(activity, request.intent)
        }
        shadowOf(activity).nextStartedActivity?.let {
            say("note", "On a phone this opens ${it.dataString ?: it.action}")
        }
        val notifications = shadowOf(activity.getSystemService(NotificationManager::class.java)).allNotifications
        val fresh = notifications.filter(shownNotifications::add)
        if (System.nanoTime() - startedAt < 8_000_000_000) return // About the sample data.
        fresh.forEach { shown ->
            val text = listOf("android.title", "android.text").mapNotNull { shown.extras.getCharSequence(it) }
            say("note", "Notification: ${text.joinToString(". ")}")
        }
    }

    /** A phone shows its settings, where the user allows it. Here it is allowed at once. */
    private fun giveAccess(asked: Intent) {
        val service = asked.getStringExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME)
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", service)
        app.container.playbackMonitor.refreshAccess()
        say("note", "On a phone this opens Android's settings. Here access is now given.")
    }

    /** A phone lets you choose a file; here a backup is always written to, and read from, one folder. */
    private fun pickFile(activity: Activity, asked: Intent) {
        if (asked.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)?.contains("video/*") == true) {
            val number = PretendFiles.next()
            say("note", "On a phone you choose a file. Here it is ${PretendFiles.name(number)}")
            shadowOf(activity).receiveResult(asked, Activity.RESULT_OK, Intent().setData(PretendFiles.address(number)))
            return
        }
        val file = File(folder, "backup/seenly-test-backup.json").apply { parentFile!!.mkdirs() }
        val exporting = asked.action == Intent.ACTION_CREATE_DOCUMENT
        val importing = asked.action == Intent.ACTION_OPEN_DOCUMENT || asked.action == Intent.ACTION_GET_CONTENT
        if (exporting || (importing && file.exists())) {
            say("note", if (exporting) "Saved to $file" else "Read from $file")
            val address = Uri.parse("content://seenly.test/${file.name}")
            val files = shadowOf(activity.contentResolver)
            if (exporting) files.registerOutputStreamSupplier(address) { file.outputStream() } else files.registerInputStreamSupplier(address) { file.inputStream() }
            shadowOf(activity).receiveResult(asked, Activity.RESULT_OK, Intent().setData(address))
        } else {
            say("note", if (importing) "Export a test backup first" else "On a phone this opens ${asked.action}")
            shadowOf(activity).receiveResult(asked, Activity.RESULT_CANCELED, null)
        }
    }

    @OptIn(DelicateCoilApi::class)
    private fun showSamplePictures(app: SeenlyApp) {
        val real = app.container.imageLoader
        val samples = Interceptor { chain ->
            val name = chain.request.data.toString()
            if (name.startsWith(SAMPLE_PICTURE)) {
                val art = name.removePrefix(SAMPLE_PICTURE)
                val real = SampleArt.address(art)?.let { chain.withRequest(chain.request.newBuilder().data(it).build()).proceed() }
                if (real is SuccessResult) return@Interceptor real
                val file = File(System.getProperty("live.samples")!!, "${SampleArt.drawing(art)}.png")
                SuccessResult(BitmapFactory.decodeFile(file.path).asImage(), chain.request, DataSource.MEMORY)
            } else {
                chain.proceed()
            }
        }
        SingletonImageLoader.setUnsafe(real.newBuilder().components { add(samples) }.build())
    }

    private fun say(kind: String, text: String) = message(if (kind == "ready") 2 else 3, text.toByteArray())

    private fun message(kind: Int, vararg parts: ByteArray) = synchronized(out) {
        out.writeByte(kind)
        out.writeInt(parts.sumOf { it.size })
        parts.forEach(out::write)
        out.flush()
    }

    private inner class Screen {
        private val width = screenWidth
        private val height = screenHeight
        private val picture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        private val canvas = Canvas(picture)
        private val free = ArrayBlockingQueue<ByteArray>(2).apply { repeat(2) { add(ByteArray(width * height * 4)) } }
        private var before = ByteArray(width * height * 4)

        // Comparing and sending happen here, so the app's own thread can go on.
        private val sender = Executors.newSingleThreadExecutor { Thread(it).apply { isDaemon = true } }

        val ready get() = free.isNotEmpty()

        /** Windows keeps blue first in its pictures; the page wants red first. */
        private val blueFirst = run {
            val one = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
            ByteArray(4).also { one.copyPixelsToBuffer(ByteBuffer.wrap(it)) }[0] == 0.toByte()
        }

        private fun swapRedAndBlue(bytes: ByteArray) {
            var at = 0
            while (at < bytes.size) {
                val blue = bytes[at]
                bytes[at] = bytes[at + 2]
                bytes[at + 2] = blue
                at += 4
            }
        }

        fun send() {
            val began = System.nanoTime()
            canvas.drawColor(Color.BLACK)
            windows().forEach { view ->
                val params = view.layoutParams as? WindowManager.LayoutParams
                if (params != null && params.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND != 0) {
                    canvas.drawColor(Color.argb((params.dimAmount * 255).toInt(), 0, 0, 0))
                }
                val at = place(view)
                canvas.save()
                canvas.translate(at[0].toFloat(), at[1].toFloat())
                view.draw(canvas)
                canvas.restore()
            }
            val now = free.take()
            picture.copyPixelsToBuffer(ByteBuffer.wrap(now))
            val whole = fullPicture
            fullPicture = false
            val input = lastInput
            val took = ((System.nanoTime() - began) / 10_000).toInt()
            sender.execute { compareAndSend(now, whole, input, took) }
        }

        private fun compareAndSend(now: ByteArray, whole: Boolean, input: Int, took: Int) {
            val row = width * 4
            fun same(y: Int) = Arrays.mismatch(now, y * row, (y + 1) * row, before, y * row, (y + 1) * row) < 0
            var top = 0
            var bottom = height
            if (!whole) {
                while (top < height && same(top)) top++
                while (bottom > top && same(bottom - 1)) bottom--
            }
            val head = ByteBuffer.allocate(24).putInt(input).putInt(width).putInt(height).putInt(top).putInt(bottom).putInt(took)
            val part = if (top < bottom) now.copyOfRange(top * row, bottom * row) else ByteArray(0)
            if (blueFirst) swapRedAndBlue(part)
            unsent.incrementAndGet()
            message(1, head.array(), part)
            free.add(before)
            before = now
        }
    }
}
