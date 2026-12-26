package dev.thermalex.deskshell

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RuntimeShader
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.View

/**
 * 液态玻璃效果。页面背景由着色器画出，玻璃卡片用同一个函数取“背后”的颜色，
 * 在边缘做折射、中间做磨砂，再加一圈受光的亮边。需要 Android 13；更早的系统用普通半透明卡片。
 */
object Glass {
    fun apply(page: View, vararg cards: View) {
        if (Build.VERSION.SDK_INT < 33) {
            page.setBackgroundResource(R.drawable.page_fallback)
            cards.forEach { it.setBackgroundResource(R.drawable.card_fallback) }
            return
        }
        page.background = SceneDrawable(page, null)
        cards.forEach { card ->
            card.background = SceneDrawable(card, page)
            card.clipToOutline = true
        }
        page.viewTreeObserver.addOnScrollChangedListener { cards.forEach { it.invalidate() } }
    }

    private const val SCENE = """
        uniform float2 scene;
        uniform float dp;

        half3 orb(half3 under, float2 p, float2 c, float r, half3 lit, half3 shade) {
            float d = length(p - c) / r;
            half3 body = mix(lit, shade, half(clamp(dot((p - c) / r, float2(0.45, 0.7)) * 0.6 + 0.5, 0.0, 1.0)));
            half3 glow = under + lit * half(0.22 * exp(-2.6 * max(d - 1.0, 0.0)));
            return mix(glow, body, half(1.0 - smoothstep(0.93, 1.03, d)));
        }

        half3 at(float2 p) {
            float m = min(scene.x, scene.y);
            half3 c = mix(half3(0.055, 0.058, 0.075), half3(0.028, 0.030, 0.040), half(p.y / scene.y));
            c = orb(c, p, float2(scene.x * 0.90, scene.y * 0.27), m * 0.30, half3(0.23, 0.51, 0.96), half3(0.06, 0.16, 0.42));
            c = orb(c, p, float2(scene.x * 0.08, scene.y * 0.70), m * 0.24, half3(0.16, 0.62, 0.74), half3(0.03, 0.18, 0.28));
            return c;
        }
    """

    private const val PAGE = SCENE + """
        half4 main(float2 p) { return half4(at(p), 1.0); }
    """

    private const val CARD = SCENE + """
        uniform float2 origin;
        uniform float2 size;
        uniform float radius;

        half4 main(float2 p) {
            float2 h = size * 0.5;
            float2 q = p - h;
            float2 a = abs(q) - h + radius;
            float inside = -(length(max(a, 0.0)) + min(max(a.x, a.y), 0.0) - radius);
            float2 n = (a.x > 0.0 && a.y > 0.0) ? normalize(a) : (a.x > a.y ? float2(1.0, 0.0) : float2(0.0, 1.0));
            n *= sign(q);

            float edge = clamp(1.0 - inside / (22.0 * dp), 0.0, 1.0);
            float2 s = origin + p - n * edge * edge * edge * 46.0 * dp;

            half3 c = half3(0.0);
            for (int i = 0; i < 12; i++) {
                float t = float(i) * 2.399963;
                float r = sqrt((float(i) + 0.5) / 12.0) * mix(30.0, 5.0, edge) * dp;
                c += at(s + float2(cos(t), sin(t)) * r);
            }
            c /= 12.0;
            c = mix(c, half3(0.13, 0.13, 0.155), half(mix(0.52, 0.20, edge)));

            float light = dot(n, normalize(float2(-0.5, -0.85)));
            float rim = 1.0 - smoothstep(0.4 * dp, 1.6 * dp, inside);
            c += half(rim * (0.10 + 0.42 * max(light, 0.0) + 0.20 * max(-light, 0.0)));
            c += half(0.05 * edge * edge * max(light, 0.0));
            return half4(c, 1.0);
        }
    """

    /** page 为 null 时画整页背景，否则画浮在 page 上的玻璃。 */
    @SuppressLint("NewApi")
    private class SceneDrawable(private val view: View, private val page: View?) : Drawable() {
        private val shader = RuntimeShader(if (page == null) PAGE else CARD)
        private val paint = Paint().also { it.shader = shader }
        private val density = view.resources.displayMetrics.density
        private val mine = IntArray(2)
        private val base = IntArray(2)

        override fun draw(canvas: Canvas) {
            val host = page ?: view
            shader.setFloatUniform("scene", host.width.toFloat(), host.height.toFloat())
            shader.setFloatUniform("dp", density)
            if (page != null) {
                view.getLocationInWindow(mine)
                page.getLocationInWindow(base)
                shader.setFloatUniform("origin", (mine[0] - base[0]).toFloat(), (mine[1] - base[1]).toFloat())
                shader.setFloatUniform("size", bounds.width().toFloat(), bounds.height().toFloat())
                shader.setFloatUniform("radius", RADIUS_DP * density)
            }
            canvas.drawRect(bounds, paint)
        }

        override fun getOutline(outline: Outline) {
            if (page == null) outline.setRect(bounds) else outline.setRoundRect(bounds, RADIUS_DP * density)
        }

        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(filter: ColorFilter?) = Unit

        @Deprecated("系统接口要求实现")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    private const val RADIUS_DP = 26f
}
