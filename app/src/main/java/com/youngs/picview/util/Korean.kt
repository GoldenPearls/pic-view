package com.youngs.picview.util

/**
 * 받침에 따라 갈리는 조사·어미를 고릅니다.
 *
 * 빛 구간 이름을 문장에 넣으면 "지금은 야간**이에요**" 와 "지금은 일출
 * 골든아워**예요**" 로 어미가 갈립니다. 하나로 고정하면 여덟 구간 중 절반이
 * 어색해지고, 앱이 한국어를 모르는 것처럼 보입니다.
 *
 * 한글 음절은 유니코드에서 (초성, 중성, 종성) 순으로 규칙적으로 배열돼 있어
 * 종성 인덱스만 보면 받침 유무를 알 수 있습니다.
 */
fun String.byBatchim(withBatchim: String, withoutBatchim: String): String {
    val last = trimEnd().lastOrNull() ?: return withoutBatchim
    if (last !in '가'..'힣') return withoutBatchim
    return if ((last - '가') % 28 != 0) withBatchim else withoutBatchim
}

private const val ONSETS = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ"

/** 겹모음과 겹받침은 자판에서 누르는 차례대로 풀어 둡니다. */
private val VOWELS = listOf(
    "ㅏ", "ㅐ", "ㅑ", "ㅒ", "ㅓ", "ㅔ", "ㅕ", "ㅖ", "ㅗ", "ㅗㅏ", "ㅗㅐ", "ㅗㅣ",
    "ㅛ", "ㅜ", "ㅜㅓ", "ㅜㅔ", "ㅜㅣ", "ㅠ", "ㅡ", "ㅡㅣ", "ㅣ"
)
private val CODAS = listOf(
    "", "ㄱ", "ㄲ", "ㄱㅅ", "ㄴ", "ㄴㅈ", "ㄴㅎ", "ㄷ", "ㄹ", "ㄹㄱ", "ㄹㅁ", "ㄹㅂ", "ㄹㅅ",
    "ㄹㅌ", "ㄹㅍ", "ㄹㅎ", "ㅁ", "ㅂ", "ㅂㅅ", "ㅅ", "ㅆ", "ㅇ", "ㅈ", "ㅊ", "ㅋ", "ㅌ", "ㅍ", "ㅎ"
)

/** 자판에서 누르는 차례. "남원" → "ㄴㅏㅁㅇㅜㅓㄴ" */
private fun String.keystrokes(): String = buildString {
    for (char in this@keystrokes) {
        if (char !in '가'..'힣') {
            append(char)
            continue
        }
        val index = char - '가'
        append(ONSETS[index / (21 * 28)])
        append(VOWELS[index / 28 % 21])
        append(CODAS[index % 28])
    }
}

/**
 * [typed] 를 이어서 치면 이 말이 되는지.
 *
 * "가평"을 칠 때는 "갚"을, "남원"을 칠 때는 "남우"를 거칩니다. 글자가 아니라
 * 누른 차례로 견주어야 이런 중간 상태도 맞는 것으로 봅니다.
 */
fun String.startsWithTyped(typed: String): Boolean = keystrokes().startsWith(typed.keystrokes())

/**
 * 이 말 어딘가에 [typed] 가 들어 있는지. 띄어쓰기는 보지 않고, 글자를 치는
 * 중간 상태도 맞는 것으로 봅니다("우화ㅈ" → "우화정(내장산)").
 */
fun String.containsTyped(typed: String): Boolean {
    val query = typed.filterNot { it.isWhitespace() }
    val text = filterNot { it.isWhitespace() }
    return query.isEmpty() || text.indices.any { text.substring(it).startsWithTyped(query) }
}
