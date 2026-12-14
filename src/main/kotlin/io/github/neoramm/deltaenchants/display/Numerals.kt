package io.github.neoramm.deltaenchants.display

object Numerals {

  private const val MAX_ROMAN = 3999
  private val VALUES = intArrayOf(1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1)
  private val SYMBOLS = arrayOf("M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I")

  fun roman(value: Int): String {
    if (value !in 1..MAX_ROMAN) {
      return value.toString()
    }
    val out = StringBuilder()
    var rest = value
    for (i in VALUES.indices) {
      while (rest >= VALUES[i]) {
        out.append(SYMBOLS[i])
        rest -= VALUES[i]
      }
    }
    return out.toString()
  }

  fun level(value: Int, roman: Boolean): String = if (roman) roman(value) else value.toString()
}
