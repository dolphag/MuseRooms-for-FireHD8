package io.github.muserooms.hd8

/** 縦横比の違う画面のための配置。 */
internal object Hd8Layout {
    /** 再生中カードのジャケットの上端。縦に長いカードでは余った高さの中央に置く（960x480 では [pad] のまま）。 */
    fun artY(pad: Int, contentBottom: Int, art: Int): Int = pad + (contentBottom - pad - art).coerceAtLeast(0) / 2
}
