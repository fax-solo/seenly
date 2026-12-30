package com.seenly.app.live

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.widget.TextView
import kotlin.system.exitProcess
import org.junit.Test
import org.junit.runner.JUnitCore
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Starting simulated Android takes most of the time, and does not depend on the app. So it
 * is started ahead, and waits. The app's own classes are read only after "go", when
 * start.mjs has put the newly built ones in place.
 */
object Standby {
    @JvmStatic
    fun main(args: Array<String>) {
        JUnitCore.runClasses(WarmUp::class.java).failures.forEach { println("Warm-up: ${it.trace}") }
        println("waiting")
        if (readlnOrNull() != "go") exitProcess(0)
        val result = JUnitCore.runClasses(Class.forName("com.seenly.app.live.LivePhone"))
        result.failures.forEach { println(it.trace) }
        exitProcess(1)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, shadows = [AndroidStart::class])
class WarmUp {
    @Test
    fun drawSomething() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setContentView(TextView(activity).apply { text = "Seenly" })
        val view = activity.window.decorView
        view.draw(Canvas(Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)))
    }
}
