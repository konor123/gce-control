package com.ju.gcecontrol

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 화면 하단 로그 (메모리 보관, 최근 200줄). pocket-locker와 같은 방식. */
object LogStore {
    private const val MAX = 200
    private val lines = ArrayDeque<String>()
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.KOREA)

    @Synchronized
    fun add(msg: String) {
        lines.addFirst("${fmt.format(Date())}  $msg")
        while (lines.size > MAX) lines.removeLast()
    }

    /** 최신순 텍스트 */
    @Synchronized
    fun text(): String = lines.joinToString("\n")
}
