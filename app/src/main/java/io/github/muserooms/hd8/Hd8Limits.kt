package io.github.muserooms.hd8

/** フォーク元と違う値にしている上限。 */
internal object Hd8Limits {
    /**
     * 保存できるアクション（動画）の本数。フォーク元は 16。
     * 再生は 1 本ずつで、一覧もファイル名だけを読むため、増えるのは保存容量だけ。
     * 1 本は最大 24 MiB なので、最悪でも 32 本で 768 MiB。空き容量は保存のたびに RoomControls が確かめる。
     */
    const val MAX_ACTIONS = 32
}
