package com.chattingku

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.VideoView
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider

private fun Context.activity(): Activity? =
    this as? Activity ?: (this as? ContextWrapper)?.baseContext?.activity()

// Panggil di dalam Dialog: jendelanya disamakan dengan layar penuh, termasuk di balik status bar
@Composable
fun FullScreenDialog() {
    val view = LocalView.current
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        val main = view.context.activity()?.window ?: return@SideEffect
        val params = WindowManager.LayoutParams()
        params.copyFrom(main.attributes)
        params.type = window.attributes.type
        if (Build.VERSION.SDK_INT >= 28) params.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        window.attributes = params
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        window.setDimAmount(0f)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
    }
}

// Video tegak memenuhi layar (tepinya terpotong); video mendatar tetap utuh
class FillVideoView(context: Context) : VideoView(context) {
    private var videoWidth = 0
    private var videoHeight = 0

    fun setVideoSize(width: Int, height: Int) {
        videoWidth = width
        videoHeight = height
        requestLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        if (videoWidth == 0 || videoHeight == 0) return setMeasuredDimension(width, height)
        val x = width.toFloat() / videoWidth
        val y = height.toFloat() / videoHeight
        val scale = if (videoHeight > videoWidth) maxOf(x, y) else minOf(x, y)
        setMeasuredDimension((videoWidth * scale).toInt(), (videoHeight * scale).toInt())
    }
}
