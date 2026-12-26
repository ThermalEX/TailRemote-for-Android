package dev.thermalex.deskshell

import android.os.Build
import android.view.View
import android.view.WindowInsets

/** 内容可以铺到系统栏后面，但按钮和文字要避开系统栏、刘海和键盘。 */
@Suppress("DEPRECATION")
fun padForSystemBars(view: View) {
    val (l, t, r, b) = listOf(view.paddingLeft, view.paddingTop, view.paddingRight, view.paddingBottom)
    view.setOnApplyWindowInsetsListener { v, insets ->
        if (Build.VERSION.SDK_INT >= 30) {
            val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
            v.setPadding(l + i.left, t + i.top, r + i.right, b + i.bottom)
        } else {
            v.setPadding(l + insets.systemWindowInsetLeft, t + insets.systemWindowInsetTop, r + insets.systemWindowInsetRight, b + insets.systemWindowInsetBottom)
        }
        insets
    }
}
