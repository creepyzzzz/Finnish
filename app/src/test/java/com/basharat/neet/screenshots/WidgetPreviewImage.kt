package com.basharat.neet.screenshots

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import com.basharat.neet.R
import java.io.File
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * v0.26.2: renders the widget picker's preview layout (layout/widget_preview.xml) to the PNG used as
 * android:previewImage (ColorOS and launchers that ignore previewLayout show it). xxhdpi, 300 x 240 dp.
 *
 *   ./gradlew :app:testDebugUnitTest -Pscreenshots --tests '*WidgetPreviewImage*'
 *
 * Output: build/widget-preview/widget_preview_image{,_night}.png -> copy to res/drawable-nodpi and drawable-night-nodpi.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
class WidgetPreviewImage {
    private fun render(name: String) {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val d = ctx.resources.displayMetrics.density
        val w = (300 * d).toInt()
        val h = (240 * d).toInt()
        val parent = FrameLayout(ctx)
        val v = LayoutInflater.from(ctx).inflate(R.layout.widget_preview, parent, false)
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        val dir = File("build/widget-preview").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun light() = render("widget_preview_image")

    @Test fun night() {
        RuntimeEnvironment.setQualifiers("+night")
        render("widget_preview_image_night")
    }
}
