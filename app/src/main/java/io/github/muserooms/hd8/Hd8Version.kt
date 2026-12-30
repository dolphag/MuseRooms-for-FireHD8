package io.github.muserooms.hd8

import io.github.muserooms.service.AppUpdater

/**
 * このフォークのバージョン。「0.5.0-hd8-2」は、フォーク元の 0.5.0 をもとにした 2 回目のリリース。
 * フォーク元と同じ番号にすると、取り込んだときにタグがぶつかるので分けている。
 */
internal object Hd8Version {
    private val FORM = Regex("""(\d+\.\d+\.\d+)-hd8-([1-9]\d{0,3})""")

    /** 比べるための数の並び。このフォークの形でなければ null。 */
    fun parse(v: String): List<Int>? {
        val m = FORM.matchEntire(v) ?: return null
        return AppUpdater.parseVersion(m.groupValues[1])?.plus(m.groupValues[2].toInt())
    }

    /** もとにしたフォーク元のバージョン。更新履歴（muserooms.history）はフォーク元の番号で書かれている。 */
    fun base(v: String): String = v.substringBefore("-hd8-")

    /** どちらもこのフォークのバージョンなら、[candidate] のほうが新しいか。違えば null で、フォーク元の比べ方に任せる。 */
    fun isNewer(candidate: String, current: String): Boolean? {
        val a = parse(candidate) ?: return null
        val b = parse(current) ?: return null
        return a.zip(b).firstOrNull { (x, y) -> x != y }?.let { (x, y) -> x > y } ?: false
    }
}
